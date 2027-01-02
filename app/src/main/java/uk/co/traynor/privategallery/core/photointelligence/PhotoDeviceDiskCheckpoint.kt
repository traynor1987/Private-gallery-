package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Device-only persisted progress; no URI, grant, original, or
 * owner credential plaintext is stored. Resume requires fresh credential and
 * exact new system-picker selection. This is not a permission ledger. */
internal class PhotoDeviceDiskCheckpoint private constructor(
    private val root:File,
    private val key:SecretKey,
    private val selection:List<String>,
    private val live:()->Boolean,
) {
    companion object {
        private const val ALIAS="nova.device.picker.checkpoint.v1"
        private const val DIRECTORY="device-picker-checkpoint-v1"
        private val lock=Any()
        private val identity=PhotoModelAssets.SEMANTIC_SHA+":"+PhotoModelAssets.SENSITIVE_SHA+":"+PhotoModelAssets.TOKENIZER_SHA
        private fun keystore()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        private fun root(context:Context)=File(context.noBackupFilesDir,DIRECTORY)
        internal fun hasCommittedFile(file:AtomicFile):Boolean =
            file.baseFile.exists() || File(file.baseFile.path+".bak").exists()
        private fun requireLive(live:()->Boolean)=check(live()){"Device checkpoint authorization ended"}
        /** Cryptographic erase precedes file cleanup; never adopt an old key. */
        private fun clearLocked(context:Context){
            val store=keystore()
            if(store.containsAlias(ALIAS))store.deleteEntry(ALIAS)
            check(!store.containsAlias(ALIAS)){"Could not revoke device checkpoint"}
            val dir=root(context)
            if(dir.exists())check(dir.deleteRecursively()){"Could not remove device checkpoint"}
        }
        fun clear(context:Context)=synchronized(lock){clearLocked(context)}
        fun open(context:Context,selection:List<String>,resume:Boolean,live:()->Boolean):PhotoDeviceDiskCheckpoint=synchronized(lock){
            requireLive(live)
            // Re-enrollment deliberately does NOT restore or take URI permissions.
            val dir=root(context)
            if(!resume){
                clearLocked(context)
                requireLive(live)
                check(dir.mkdirs())
                val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
                generator.init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).setRandomizedEncryptionRequired(true)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(300,KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .setUnlockedDeviceRequired(true).build())
                generator.generateKey()
            }
            requireLive(live)
            val key=keystore().getKey(ALIAS,null) as? SecretKey ?:error("No device checkpoint")
            val result=PhotoDeviceDiskCheckpoint(dir,key,selection.toList(),live)
            if(resume)result.verifyMarker() else result.createMarker()
            requireLive(live)
            result
        }
    }
    private fun binding(ordinal:Int,revision:ByteArray?)=PhotoDeviceCheckpointCodec.binding(selection,identity,ordinal,revision)
    private fun file(ordinal:Int)=AtomicFile(File(root,if(ordinal<0)"checkpoint" else "row-$ordinal"))
    private fun write(file:AtomicFile,bytes:ByteArray){
        requireLive(live)
        val stream=file.startWrite()
        try{stream.write(bytes);requireLive(live)}catch(failure:Throwable){file.failWrite(stream);throw failure}
        file.finishWrite(stream)
        // AtomicFile may report filesystem failure through Android logging;
        // verify the actual published envelope before counting progress.
        val readBack=read(file,bytes.size)
        try{check(java.security.MessageDigest.isEqual(bytes,readBack))}finally{readBack.fill(0)}
        requireLive(live)
    }
    private fun read(file:AtomicFile,max:Int):ByteArray {
        requireLive(live)
        val bytes=file.openRead().use{it.readNBytes(max+1)}
        check(bytes.size==max)
        requireLive(live)
        return bytes
    }
    private fun createMarker(){
        val aad=binding(-1,null)
        val bytes=PhotoDeviceCheckpointCodec.createMarker(key,aad)
        try{write(file(-1),bytes)}finally{bytes.fill(0);aad.fill(0)}
    }
    private fun verifyMarker(){
        val aad=binding(-1,null)
        val bytes=read(file(-1),36)
        try{PhotoDeviceCheckpointCodec.verifyMarker(key,aad,bytes);requireLive(live)}
        finally{bytes.fill(0);aad.fill(0)}
    }
    fun restore(ordinal:Int,revision:ByteArray):PhotoDeviceCheckpointCodec.Record?=synchronized(lock){
        requireLive(live)
        val f=file(ordinal)
        // Missing row is unprocessed; ambiguous/corrupt/changed rows fail closed.
        // Android's AtomicFile exposes baseFile, not exists(). A legacy .bak
        // is a committed recovery candidate and must be authenticated,
        // not silently treated as an unprocessed row. A lone .new is
        // uncommitted and may safely be replaced by the next write.
        if(!hasCommittedFile(f))return@synchronized null
        val aad=binding(ordinal,revision)
        val bytes=read(f,2084)
        try{
            val record=PhotoDeviceCheckpointCodec.decode(key,aad,bytes)
            try{requireLive(live);record}catch(failure:Throwable){record.close();throw failure}
        }finally{bytes.fill(0);aad.fill(0)}
    }
    fun put(ordinal:Int,revision:ByteArray,vector:FloatArray,sensitive:Double)=synchronized(lock){
        requireLive(live)
        val aad=binding(ordinal,revision)
        val bytes=PhotoDeviceCheckpointCodec.encode(key,aad,vector,sensitive)
        try{write(file(ordinal),bytes)}finally{bytes.fill(0);aad.fill(0)}
    }
}
