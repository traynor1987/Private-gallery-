package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.*
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Independent, encrypted, no-backup journal. Rows are committed before their cursor.
 * Row numbers reveal only the amount of committed work, not MediaStore identifiers.
 * This journal never supplies permission, and only a new live session may open it. */
internal class PhotoWholeGalleryStore private constructor(
    private val dir:File, private val key:SecretKey, private val live:()->Boolean
) {
    data class Volume(val name:String,val version:String,val generation:Long)
    data class State(val volumes:List<Volume>,val volume:Int=0,val lastId:Long=0,
        val indexed:Int=0,val skipped:Int=0) {
        val count get()=Math.addExact(indexed,skipped)
        val finished get()=volume==volumes.size
    }
    data class Row(val volume:Int,val id:Long,val digest:ByteArray,val vector:FloatArray,val sensitive:Double):AutoCloseable {
        override fun close(){digest.fill(0);vector.fill(0f)}
    }
    companion object {
        private const val ALIAS="nova.device.whole.gallery.v1"
        private const val DIRECTORY="device-whole-gallery-v1"
        private val mutex=Any()
        private val modelBinding=("whole-gallery-v1:"+PhotoModelAssets.SEMANTIC_SHA+":"+PhotoModelAssets.SENSITIVE_SHA+":"+PhotoModelAssets.TOKENIZER_SHA).toByteArray(Charsets.UTF_8)
        private fun keys()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        private fun dir(c:Context)=File(c.noBackupFilesDir,DIRECTORY)
        private fun clearLocked(c:Context){
            val k=keys()
            if(k.containsAlias(ALIAS))k.deleteEntry(ALIAS)
            check(!k.containsAlias(ALIAS))
            val d=dir(c);if(d.exists())check(d.deleteRecursively())
        }
        fun clear(c:Context)=synchronized(mutex){clearLocked(c)}
        fun open(c:Context,fresh:Boolean,volumes:List<Volume>,live:()->Boolean):PhotoWholeGalleryStore=synchronized(mutex){
            check(live())
            if(fresh){
                clearLocked(c);check(live());check(dir(c).mkdirs())
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
                    init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).setRandomizedEncryptionRequired(true)
                        .setUserAuthenticationRequired(true)
                        .setUserAuthenticationParameters(1800,KeyProperties.AUTH_DEVICE_CREDENTIAL)
                        .setUnlockedDeviceRequired(true).build())
                    generateKey()
                }
            }
            check(live())
            val result=PhotoWholeGalleryStore(dir(c),keys().getKey(ALIAS,null) as? SecretKey ?:error("No encrypted gallery index"),live)
            if(fresh)result.writeState(State(volumes))
            val state=result.state()
            check(PhotoWholeGalleryPolicy.sameSnapshot(state.volumes,volumes)){"Gallery changed; start a new index"}
            check(live());result
        }
    }
    private fun atomic(name:String)=AtomicFile(File(dir,name))
    private fun aad(name:String)=name.toByteArray(Charsets.US_ASCII)
    private fun seal(name:String,plain:ByteArray):ByteArray {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        val iv=cipher.iv;check(iv.size==12)
        cipher.updateAAD(modelBinding);cipher.updateAAD(aad(name))
        return iv+cipher.doFinal(plain)
    }
    private fun unseal(name:String,sealed:ByteArray):ByteArray {
        check(sealed.size>=28)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,sealed,0,12))
            updateAAD(modelBinding);updateAAD(aad(name))
            doFinal(sealed,12,sealed.size-12)
        }
    }
    private class WipingOutput:ByteArrayOutputStream(){
        fun destroy(){buf.fill(0);reset()}
    }
    private fun bytes(write:(DataOutputStream)->Unit):ByteArray {
        val out=WipingOutput()
        return try{DataOutputStream(out).use(write);out.toByteArray()}finally{out.destroy()}
    }
    private fun write(name:String,plain:ByteArray){
        var envelope:ByteArray?=null
        try{
            check(live());val sealed=seal(name,plain);envelope=sealed
            val f=atomic(name);val stream=f.startWrite()
            try{stream.write(sealed);check(live())}catch(t:Throwable){f.failWrite(stream);throw t}
            f.finishWrite(stream)
            val back=f.openRead().use{it.readNBytes(sealed.size+1)}
            try{check(MessageDigest.isEqual(sealed,back))}finally{back.fill(0)}
            check(live())
        }finally{envelope?.fill(0);plain.fill(0)}
    }
    private fun read(name:String,bound:Int):ByteArray {
        check(live());val sealed=atomic(name).openRead().use{it.readNBytes(bound+29)}
        try{check(sealed.size<=bound+28);return unseal(name,sealed)}finally{sealed.fill(0)}
    }
    private fun writeState(s:State)=write("cursor",bytes{out->
        out.writeInt(s.volumes.size)
        for(v in s.volumes){out.writeUTF(v.name);out.writeUTF(v.version);out.writeLong(v.generation)}
        out.writeInt(s.volume);out.writeLong(s.lastId);out.writeInt(s.indexed);out.writeInt(s.skipped)
    })
    fun state():State=synchronized(mutex){
        val data=read("cursor",128*1024)
        try{DataInputStream(ByteArrayInputStream(data)).use{input->
            val n=input.readInt();check(n in 1..128)
            val volumes=(0 until n).map {
                Volume(input.readUTF(),input.readUTF(),input.readLong()).also{check(it.name.isNotBlank()&&it.version.isNotBlank()&&it.generation>=0)}
            }
            val s=State(volumes,input.readInt(),input.readLong(),input.readInt(),input.readInt())
            check(s.volume in 0..n&&s.lastId>=0&&s.indexed>=0&&s.skipped>=0&&s.count>=0&&input.read()==-1)
            check(live());s
        }}finally{data.fill(0)}
    }
    /** Only current journal position may be advanced; torn writes leave at most
     * an unreachable orphan row which is overwritten on the next attempt. */
    fun put(s:State,id:Long,row:Row?):State=synchronized(mutex){
        check(live()&&state()==s&&PhotoWholeGalleryPolicy.canAdvance(s.volume,s.volumes.size,s.lastId,id))
        val next=if(row!=null){
            check(row.volume==s.volume&&row.id==id&&row.digest.size==32&&row.vector.size==512&&row.vector.all{it.isFinite()}&&row.sensitive in 0.0..1.0)
            write("row-"+s.indexed,bytes{out->
                out.writeInt(row.volume);out.writeLong(row.id);out.write(row.digest)
                row.vector.forEach{out.writeFloat(it)};out.writeDouble(row.sensitive)
            })
            s.copy(lastId=id,indexed=Math.addExact(s.indexed,1))
        }else s.copy(lastId=id,skipped=Math.addExact(s.skipped,1))
        writeState(next);next
    }
    fun nextVolume(s:State):State=synchronized(mutex){
        check(live()&&state()==s&&!s.finished)
        s.copy(volume=s.volume+1,lastId=0).also(::writeState)
    }
    fun row(s:State,n:Int):Row=synchronized(mutex){
        check(live()&&PhotoWholeGalleryPolicy.committedRow(n,s.indexed))
        val data=read("row-"+n,2100)
        try{DataInputStream(ByteArrayInputStream(data)).use{input->
            val volume=input.readInt();val id=input.readLong();val digest=ByteArray(32);input.readFully(digest)
            val vector=FloatArray(512){input.readFloat()};val sensitive=input.readDouble()
            val result=Row(volume,id,digest,vector,sensitive)
            try{
                check(volume in s.volumes.indices&&id>0&&vector.all{it.isFinite()}&&sensitive in 0.0..1.0&&input.read()==-1&&live())
                result
            }catch(t:Throwable){result.close();throw t}
        }}finally{data.fill(0)}
    }
}
