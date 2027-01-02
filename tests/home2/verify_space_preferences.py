from pathlib import Path
import subprocess, tempfile, os, shutil, re, xml.etree.ElementTree as ET
"""Focused host checks using real SpaceContext/VaultCipher, minimal Android and lease fixtures.

The native instrumentation tests exercise EvidenceAccess on device. This runner checks
the adapter contract without a device. Requires JDK 17 and cached Kotlin compiler jars.
Set JAVA_HOME and GRADLE_USER_HOME when those tools are not in their usual locations.
"""
root=Path(__file__).resolve().parents[2]
work=Path(tempfile.mkdtemp(prefix='space-preferences-'));print('Fixture directory:',work); src=work/'src'; out=work/'classes'; src.mkdir(exist_ok=True);out.mkdir(exist_ok=True)
java={
'android/content/Context.java':"""package android.content; public abstract class Context { public static final int MODE_PRIVATE=0; public Context getApplicationContext(){return this;} public abstract SharedPreferences getSharedPreferences(String name,int mode); }""",
'android/content/ContextWrapper.java':"""package android.content; public class ContextWrapper extends Context { public ContextWrapper(Context base){} public SharedPreferences getSharedPreferences(String n,int m){throw new AssertionError("Framework preferences touched");} }""",
'android/content/SharedPreferences.java':"""package android.content; import java.util.*; public interface SharedPreferences { Map<String,?> getAll(); String getString(String k,String d); Set<String> getStringSet(String k,Set<String>d); int getInt(String k,int d);long getLong(String k,long d);float getFloat(String k,float d);boolean getBoolean(String k,boolean d);boolean contains(String k);Editor edit();void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface Editor {Editor putString(String k,String v);Editor putStringSet(String k,Set<String>v);Editor putInt(String k,int v);Editor putLong(String k,long v);Editor putFloat(String k,float v);Editor putBoolean(String k,boolean v);Editor remove(String k);Editor clear();boolean commit();void apply();} interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);} }""",
# Android graphics is a host dependency fixture only; use the JDK decoder's bounds/read APIs.
'android/graphics/Bitmap.java':"""package android.graphics;public class Bitmap {private final int w,h;private boolean recycled;public Bitmap(int w,int h){this.w=w;this.h=h;}public int getWidth(){return w;}public int getHeight(){return h;}public boolean isMutable(){return true;}public boolean isRecycled(){return recycled;}public void eraseColor(int c){}public void recycle(){recycled=true;}}""",
'android/graphics/BitmapFactory.java':"""package android.graphics;import java.io.*;import javax.imageio.*;public class BitmapFactory {public static class Options {public boolean inJustDecodeBounds,inMutable;public int outWidth=-1,outHeight=-1,inSampleSize=1;public String outMimeType;}public static Bitmap decodeByteArray(byte[] b,int off,int len,Options o){try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(b,off,len))){var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())return null;var reader=readers.next();try{reader.setInput(input);o.outWidth=reader.getWidth(0);o.outHeight=reader.getHeight(0);o.outMimeType="image/"+reader.getFormatName().toLowerCase();if(o.outMimeType.equals("image/jpg"))o.outMimeType="image/jpeg";if(o.inJustDecodeBounds)return null;var params=reader.getDefaultReadParam();params.setSourceSubsampling(o.inSampleSize,o.inSampleSize,0,0);var image=reader.read(0,params);return image==null?null:new Bitmap(image.getWidth(),image.getHeight());}finally{reader.dispose();}}catch(Exception e){return null;}}}""",
'android/os/Looper.java':"""package android.os; public class Looper {private static final Thread MAIN=Thread.currentThread();private static final Looper LOOP=new Looper();public static Looper getMainLooper(){return LOOP;}public static Looper myLooper(){return Thread.currentThread()==MAIN?LOOP:null;}}""",
'android/os/Handler.java':"""package android.os; public class Handler {public Handler(Looper l){} public boolean post(Runnable r){r.run();return true;}}""",
'uk/co/traynor/privategallery/core/evidence/EvidenceEncryptedStore.java':"""package uk.co.traynor.privategallery.core.evidence;public class EvidenceEncryptedStore {public interface LeaseFactory{KeyLease acquire();} public interface KeyLease extends AutoCloseable{byte[] key();boolean current();void commit(CommitAction a)throws Exception;void close();}public interface CommitAction{void run()throws Exception;}}""",
'uk/co/traynor/privategallery/core/evidence/EvidenceAccess.java':"""package uk.co.traynor.privategallery.core.evidence;import java.io.*;import java.util.*;public class EvidenceAccess {public final File root;public final EvidenceCatalog.Owner owner;public final EvidenceEncryptedStore.LeaseFactory leases;public volatile boolean live=true;public volatile boolean retireOnCommit;public int acquired,closed;private final byte[] key=new byte[32];private final List<Runnable> callbacks=new ArrayList<>();public EvidenceAccess(File root,EvidenceCatalog.Owner owner){this.root=root;this.owner=owner;Arrays.fill(key,(byte)42);leases=()->{checkCurrent();acquired++;return new EvidenceEncryptedStore.KeyLease(){byte[] owned=key.clone();boolean ended;public byte[] key(){checkCurrent();return owned;}public boolean current(){return live&&!ended;}public void commit(EvidenceEncryptedStore.CommitAction a)throws Exception{synchronized(EvidenceAccess.this){if(retireOnCommit)retire();checkCurrent();if(ended)throw new IllegalStateException();a.run();checkCurrent();}}public void close(){if(!ended){ended=true;closed++;Arrays.fill(owned,(byte)0);}}};};}public boolean current(){return live;}public void checkCurrent(){if(!live)throw new IllegalStateException();}public synchronized void withRetirementBoundary(Runnable action){action.run();}public synchronized boolean publishIfCurrent(Runnable action){if(!live)return false;action.run();return true;}public AutoCloseable onRetire(Runnable action){callbacks.add(action);return ()->callbacks.remove(action);}public synchronized void retire(){live=false;for(Runnable c:new ArrayList<>(callbacks))c.run();}}"""
}
files=[]
for name,body in java.items():
 p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body);files.append(str(p))
jdk=Path(os.environ.get('JAVA_HOME','/tmp/nova-widget-tools/jdk-17.0.21+9'))/'bin'
permission_fixture_sources = [root/'app/src/main/java/uk/co/traynor/privategallery'/name for name in (
    'core/evidence/EvidenceCatalog.java',
    'core/evidence/EvidenceCodec.java',
    'core/hidden/HiddenRecordStore.java',
    'core/permissions/BuiltInTaskReadDenial.java',
    'core/permissions/CapabilityDenialStore.java',
    'core/permissions/CapabilityRestrictionEnvelope.java',
    'core/permissions/LocalCapabilityPolicy.java',
)]
subprocess.run([str(jdk/'javac'),'-d',str(out),*files,*[str(x) for x in permission_fixture_sources],*[str(p) for p in (root/'app/src/main/java/uk/co/traynor/privategallery/core/calculator').glob('*.java')],*[str(p) for p in (root/'app/src/main/java/uk/co/traynor/privategallery/core/arcade').glob('*.java')],str(root/'app/src/main/java/uk/co/traynor/privategallery/home2/WidgetRules.java'),str(root/'app/src/main/java/uk/co/traynor/privategallery/core/home2/StoredWallpaperImage.java')],check=True)
cache=Path(os.environ.get('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'caches/modules-2/files-2.1'
if not cache.is_dir(): cache=Path('/tmp/nova-widget-tools/cache/caches/modules-2/files-2.1')
# Only the compiler artifact and its declared runtime dependencies belong here.
# Gradle plugin jars also define K2JVMCompiler; a cache-wide classpath loads the wrong class.
def version_key(value): return tuple(map(int,re.findall(r"\d+",value)))
def artifact(group,name,version=None):
 module=cache/group/name
 versions=[v for v in module.iterdir() if v.is_dir()] if module.is_dir() else []
 selected=module/version if version and (module/version).is_dir() else max(versions,key=lambda v:version_key(v.name))
 matches=list(selected.glob(name+"-"+selected.name+".jar"))+list(selected.glob("*/"+name+"-"+selected.name+".jar"))
 assert len(matches)==1,(group,name,version,matches)
 return matches[0]
compiler_jar=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable')
pom=next(compiler_jar.parent.parent.glob('*/*.pom'))
model=ET.parse(pom).getroot()
compiler_jars=[compiler_jar]
for dependency in model.findall('{*}dependencies/{*}dependency'):
 group=dependency.find('{*}groupId').text;name=dependency.find('{*}artifactId').text;version=dependency.find('{*}version').text
 compiler_jars.append(artifact(group,name,version))
compiler_jars.append(artifact('org.jetbrains','annotations'))
compiler=':'.join(str(x) for x in compiler_jars)
stdlib=next(x for x in compiler_jars if x.name.startswith('kotlin-stdlib-'))
json_jar=artifact('org.json','json','20240303')
classpath=str(out)+':'+str(stdlib)+':'+str(json_jar)
compose=work/'ComposeState.kt'
compose.write_text("""package androidx.compose.runtime
import kotlin.reflect.KProperty
class MutableState<T>(var value:T)
fun <T> mutableStateOf(value:T)=MutableState(value)
fun mutableIntStateOf(value:Int)=MutableState(value)
fun mutableLongStateOf(value:Long)=MutableState(value)
operator fun <T> MutableState<T>.getValue(owner:Any?,property:KProperty<*>):T=value
operator fun <T> MutableState<T>.setValue(owner:Any?,property:KProperty<*>,next:T){value=next}
""")
kt=work/'Checks.kt'
kt.write_text(r"""package uk.co.traynor.privategallery.core.home2
import android.content.*
import java.io.File
import java.util.UUID
import uk.co.traynor.privategallery.core.backup.BackupPolicy
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore.Status
import uk.co.traynor.privategallery.home2.*
fun main(args:Array<String>){
 // Initialize the host Looper fixture from its actual main thread.
 android.os.Looper.getMainLooper()
 val root=File(args[0]).apply{deleteRecursively();mkdirs()}
 val base=ContextWrapper(null)
 val access=EvidenceAccess(File(root,"primary"),EvidenceCatalog.Owner.PRIMARY)
 val space=SpaceContext(base,access)
 fun refused(action:()->Unit){var denied=false;try{action()}catch(_:IllegalStateException){denied=true};check(denied){"retired operation accepted"}}
 check(space.applicationContext===space);check(space.spaceId=="primary");var published=false;check(space.publishIfCurrent{published=true});check(published)
 val p=space.getSharedPreferences("../../layout",0)
 val source=mutableSetOf("secret1","secret2")
 check(p.edit().putString("name","PRIVATE_NAME").putStringSet("set",source).putInt("int",7).putLong("long",Long.MAX_VALUE).putFloat("float",1.25f).putBoolean("bool",true).commit())
 source.clear();check(p.getStringSet("set",null)!!.size==2)
 p.getStringSet("set",null)!!.clear();check(p.getStringSet("set",null)!!.size==2)
 (p.all["set"] as MutableSet<*>).clear();check(p.getStringSet("set",null)!!.size==2)
 check(p.getInt("int",0)==7);check(p.getLong("long",0)==Long.MAX_VALUE);check(p.getFloat("float",0f)==1.25f);check(p.getBoolean("bool",false))
 var notices=0;val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->notices++};p.registerOnSharedPreferenceChangeListener(listener)
 val first=p.edit().putString("early","one");p.edit().putString("late","two").apply();check(first.commit());check(p.getString("late",null)=="two");check(notices==2)
 p.unregisterOnSharedPreferenceChangeListener(listener)
 p.edit().clear().putString("only","survivor").apply();check(p.all==mapOf("only" to "survivor"))
 val reopen=SpaceContext(base,access);check(reopen.getSharedPreferences("../../layout",0).getString("only",null)=="survivor");reopen.close();check(space.current())
 val wallpaper="PRIVATE_WALLPAPER".encodeToByteArray();val id=space.writeWallpaper(wallpaper);check(wallpaper.contentEquals(space.readWallpaper(id)));check(space.readWallpaper(UUID.randomUUID().toString())==null)
 root.walkTopDown().filter{it.isFile}.forEach{val raw=it.readBytes().toString(Charsets.ISO_8859_1);check(!raw.contains("PRIVATE_NAME"));check(!raw.contains("survivor"));check(!raw.contains("PRIVATE_WALLPAPER"))}
 val discarded=space.writeWallpaper("old".encodeToByteArray());space.pruneWallpapers(setOf(id));check(space.readWallpaper(discarded)==null);check(wallpaper.contentEquals(space.readWallpaper(id)))
 val file=File(access.root,"home2").listFiles()!!.single{it.name.startsWith("prefs-")};val valid=file.readBytes()
 val hiddenAccess=EvidenceAccess(File(root,"hidden"),EvidenceCatalog.Owner.HIDDEN);val hidden=SpaceContext(base,hiddenAccess);val hp=hidden.getSharedPreferences("../../layout",0);hp.edit().putString("owner","hidden").apply();val hfile=File(hiddenAccess.root,"home2").listFiles()!!.single();hfile.writeBytes(valid)
 try{hp.all;error("Foreign owner accepted")}catch(_:javax.crypto.AEADBadTagException){}
 val foreignName=space.getSharedPreferences("other-name",0);foreignName.edit().putBoolean("marker",true).apply();val other=File(access.root,"home2").listFiles()!!.single{it.name.startsWith("prefs-")&&it!=file};other.writeBytes(valid)
 try{foreignName.all;error("Foreign name accepted")}catch(_:javax.crypto.AEADBadTagException){}
 file.writeBytes(valid.clone().also{it[it.lastIndex]=(it.last().toInt() xor 1).toByte()});val corrupt=file.readBytes()
 try{p.edit().clear().commit();error("Corruption replaced")}catch(_:javax.crypto.AEADBadTagException){};check(corrupt.contentEquals(file.readBytes()));file.writeBytes(valid)
 val editor=p.edit().putString("only","stale");access.retireOnCommit=true;refused{editor.commit()};check(valid.contentEquals(file.readBytes()));check(File(access.root,"home2").listFiles()!!.none{it.name.startsWith("space-")})
 published=false;check(!space.publishIfCurrent{published=true});check(!published)
 refused{p.all};refused{editor.commit()};check(!space.current());check(access.acquired==access.closed)
 val next=EvidenceAccess(access.root,EvidenceCatalog.Owner.PRIMARY);val nextSpace=SpaceContext(base,next);check(nextSpace.getSharedPreferences("../../layout",0).getString("only",null)=="survivor");refused{p.all}
 val np=nextSpace.getSharedPreferences("../../layout",0);val ne=np.edit();nextSpace.close();refused{np.all};refused{ne.putString("fail","closed")}
 hidden.close();space.close();check(next.acquired==next.closed)
 val backupAccess=EvidenceAccess(File(root,"backup-source"),EvidenceCatalog.Owner.PRIMARY);val backupSpace=SpaceContext(base,backupAccess)
 backupSpace.getSharedPreferences("nova_mind_v1",0).edit().putString("primary","[]").putString("hidden","FOREIGN_NOTE").commit()
 backupSpace.getSharedPreferences("nova_widgets_v1",0).edit().putString("layout:primary","[{\"id\":\"slot\",\"page\":0,\"x\":0,\"y\":0,\"w\":2,\"h\":2,\"active\":0,\"items\":[{\"id\":\"note\",\"type\":\"note\",\"config\":\"PORTABLE_NOTE\"}]}]").commit()
 backupSpace.getSharedPreferences("credentials",0).edit().putString("token","NEVER_EXPORT").commit()
 val tiles=uk.co.traynor.privategallery.core.arcade.Game2048.create(71).move(0).encode()
 val snake=uk.co.traynor.privategallery.core.arcade.SnakeGame.create(72).encode()
 val arcade=uk.co.traynor.privategallery.home2.ArcadeData(backupSpace)
 arcade.save(uk.co.traynor.privategallery.core.arcade.SudokuGame.create(3,73))
 val editable=(0..80).filter{arcade.sudoku!!.given(it)==0};val finalCell=editable.last()
 editable.dropLast(1).forEach{i->arcade.save(arcade.sudoku!!.enter(i,arcade.sudoku!!.solution()[i],false))};arcade.save(arcade.sudoku!!.hint(finalCell))
 check(arcade.sudokuWins==1&&"sudoku-no-hints" !in arcade.achievements)
 repeat(3){arcade.save(arcade.sudoku!!.undo());arcade.save(arcade.sudoku!!.enter(finalCell,arcade.sudoku!!.solution()[finalCell],false));check(arcade.sudokuWins==1&&"sudoku-no-hints" !in arcade.achievements)}
 val credited=arcade.sudoku!!;arcade.save(credited.undo());val sudoku=arcade.sudoku!!.encode();check(credited.completedOnce)
 backupSpace.getSharedPreferences("nova_arcade_v1",0).edit().putString("save:2048",tiles).putString("save:snake",snake).putString("save:sudoku",sudoku).putString("recent","sudoku,2048,snake").putBoolean("sound",true).commit()
 val calculator=uk.co.traynor.privategallery.home2.CalculatorData(backupSpace)
 for((expression,expected) in listOf("-(1)+sqrt(4)" to "1","-(1)+(2)" to "1","-((2+3)*4)" to "-20","2+(3*(-4))" to "-10")){
  calculator.input(expression);calculator.sign();check(calculator.evaluate()){calculator.error.orEmpty()};check(calculator.result!!.compareTo(java.math.BigDecimal(expected).negate())==0)
  calculator.sign();check(calculator.evaluate()){calculator.error.orEmpty()};check(calculator.result!!.compareTo(java.math.BigDecimal(expected))==0)
 }
 calculator.clearHistory()
 calculator.input("0.1+0.2");check(calculator.evaluate());calculator.memory("MS");calculator.settings(scientific=true,radians=true)
 check(calculator.result==null&&calculator.history.single().result()=="0.3")
 calculator.memory("M+");check(calculator.memory!!.toPlainString()=="0.6");calculator.memory("M−");check(calculator.memory!!.toPlainString()=="0.3")
 val values=backupSpace.backupValues();check(values.keys.none{it.contains("credentials")});check(values.values.none{it.toString(Charsets.ISO_8859_1).contains("FOREIGN_NOTE")});check(values.values.any{it.toString(Charsets.ISO_8859_1).contains("PORTABLE_NOTE")})
 val missingWallpaper=UUID.randomUUID().toString();backupSpace.getSharedPreferences("nova_preview_v1",0).edit().putString("wallpaper-applied-v1","{\"image\":\"$missingWallpaper\"}").commit()
 var missingRefused=false;try{backupSpace.backupValues()}catch(_:IllegalStateException){missingRefused=true};check(missingRefused){"Missing referenced wallpaper was silently skipped"}
 backupSpace.getSharedPreferences("nova_preview_v1",0).edit().remove("wallpaper-applied-v1").commit()
 val restoreAccess=EvidenceAccess(File(root,"backup-destination"),EvidenceCatalog.Owner.PRIMARY);val restored=SpaceContext(base,restoreAccess)
 restored.getSharedPreferences("credentials",0).edit().putString("token","existing-token").commit()
 restored.restoreBackupValues(values);check(restored.getSharedPreferences("nova_mind_v1",0).getString("primary",null)=="[]");check(restored.getSharedPreferences("credentials",0).getString("token",null)=="existing-token")
 check(restored.getSharedPreferences("nova_widgets_v1",0).getString("layout:primary",null)!!.contains("PORTABLE_NOTE"))
 val restoredCalculator=uk.co.traynor.privategallery.home2.CalculatorData(restored)
 check(restoredCalculator.history.single().result()=="0.3"&&restoredCalculator.memory!!.toPlainString()=="0.3"&&restoredCalculator.scientific&&restoredCalculator.radians)
 restoredCalculator.settings(historyEnabled=false);check(restoredCalculator.history.isEmpty());restoredCalculator.input("3+4");check(restoredCalculator.evaluate());check(uk.co.traynor.privategallery.home2.CalculatorData(restored).history.isEmpty())
 val bad=values.mapValues{it.value.copyOf()};bad.values.first()[0]=99
 try{restored.restoreBackupValues(bad);error("Invalid settings accepted")}catch(_:IllegalArgumentException){}
 check(restored.getSharedPreferences("nova_mind_v1",0).getString("primary",null)=="[]")
 check(restored.getSharedPreferences("nova_arcade_v1",0).getString("save:2048",null)==tiles)
 check(restored.getSharedPreferences("nova_arcade_v1",0).getString("save:snake",null)==snake)
 check(restored.getSharedPreferences("nova_arcade_v1",0).getString("save:sudoku",null)==sudoku)
 val restoredSudoku=uk.co.traynor.privategallery.core.arcade.SudokuGame.decode(restored.getSharedPreferences("nova_arcade_v1",0).getString("save:sudoku",null)!!);check(restoredSudoku.completedOnce&&!restoredSudoku.complete())
 val restoredModel=uk.co.traynor.privategallery.home2.ArcadeData(restored);restoredModel.save(restoredModel.sudoku!!.pause(false));restoredModel.save(restoredModel.sudoku!!.enter(finalCell,restoredModel.sudoku!!.solution()[finalCell],false));check(restoredModel.sudokuWins==1)
 val finishedReopen=uk.co.traynor.privategallery.home2.ArcadeData(restored);check(finishedReopen.sudoku!!.complete()&&!finishedReopen.sudoku!!.paused)
 restoredModel.start("sudoku",0);check(!restoredModel.sudoku!!.completedOnce);for(i in 0..80)if(restoredModel.sudoku!!.given(i)==0)restoredModel.save(restoredModel.sudoku!!.enter(i,restoredModel.sudoku!!.solution()[i],false));check(restoredModel.sudokuWins==2&&"sudoku-no-hints" in restoredModel.achievements)
 check(restored.getSharedPreferences("nova_arcade_v1",0).getBoolean("sound",false))
 // Known-key malformed data must fail before any encrypted staging or swap.
 fun stringRecord(key:String,value:String):ByteArray {val out=java.io.ByteArrayOutputStream();java.io.DataOutputStream(out).use{d->fun text(s:String){val b=s.toByteArray();d.writeInt(b.size);d.write(b)};d.writeInt(1);d.writeInt(1);text(key);d.writeByte(1);text(value)};return out.toByteArray()}
 val baseline=File(restoreAccess.root,"home2").listFiles()!!.associate{it.name to it.readBytes()}
 // Wallpaper resource/schema validation must run before any ciphertext staging.
 val malformedWallpaper="not a decoded image".encodeToByteArray()
 val image=java.awt.image.BufferedImage(8,6,java.awt.image.BufferedImage.TYPE_INT_RGB)
 val imageOutput=java.io.ByteArrayOutputStream();check(javax.imageio.ImageIO.write(image,"png",imageOutput))
 val validWallpaper=imageOutput.toByteArray();StoredWallpaperImage.validateImport(validWallpaper)
 val hugeHeader=validWallpaper.copyOf();java.nio.ByteBuffer.wrap(hugeHeader,16,8).putInt(16384).putInt(16384)
 val crc=java.util.zip.CRC32();crc.update(hugeHeader,12,17);java.nio.ByteBuffer.wrap(hugeHeader,29,4).putInt(crc.value.toInt())
 try{restored.restoreBackupValues(mapOf("wallpaper:${UUID.randomUUID()}" to hugeHeader));error("Oversized wallpaper was accepted")}catch(_:IllegalArgumentException){}
 check(StoredWallpaperImage.decodeStored(hugeHeader)==null)

 try{restored.restoreBackupValues(mapOf("wallpaper:${UUID.randomUUID()}" to malformedWallpaper));error("Malformed wallpaper was accepted before settings staging")}catch(_:IllegalArgumentException){}
 check(File(restoreAccess.root,"home2").listFiles()!!.associate{it.name to it.readBytes()}.let{after->after.keys==baseline.keys&&after.all{(name,bytes)->bytes.contentEquals(baseline[name])}})
 val invalidCredit=java.util.Base64.getDecoder().decode(credited.encode()).also{it[it.lastIndex]=0}
 val malformed=listOf("nova_calculator_v1" to stringRecord("history","AAAAAQAAAAEAC3NpbigxRS0zMjMpAAEwAA=="),"nova_calculator_v1" to stringRecord("history","AAAAAQAAAAEADCgxRS0zMDApXjEuNQABMAA="),"nova_calculator_v1" to stringRecord("history","AAAAAQAAAAEADigxRS0zMDApXjk5OS41AAEwAA=="),"nova_calculator_v1" to stringRecord("history","AAAAAQAAAAEADSgxRS0xMDAwKV4wLjUAATAA"),"nova_calculator_v1" to stringRecord("history-enabled","true"),"nova_calculator_v1" to stringRecord("memory","1E+10001"),"nova_calculator_v1" to stringRecord("history","AAAAAQAAAAEAAzErMQABMwA="),"nova_arcade_v1" to stringRecord("save:sudoku",java.util.Base64.getEncoder().encodeToString(invalidCredit)),"nova_arcade_v1" to stringRecord("sound","true"),"nova_arcade_v1" to stringRecord("save:2048","bad"),"nova_arcade_v1" to stringRecord("save:snake","bad"),"nova_arcade_v1" to stringRecord("save:sudoku","bad"),"nova_widgets_v1" to stringRecord("reduced","true"),"nova_preview_v1" to stringRecord("state","{\"schema\":1,\"current\":\"primary\",\"theme\":\"dark\",\"profile\":{\"installed\":[],\"pages\":[],\"dock\":[],\"folders\":[],\"wallpaper\":{}}}"))
 malformed.forEach{(name,data)->try{restored.restoreBackupValues(mapOf("preferences:$name" to data));error("Malformed schema accepted")}catch(_:IllegalArgumentException){};val after=File(restoreAccess.root,"home2").listFiles()!!.associate{it.name to it.readBytes()};check(after.keys==baseline.keys&&after.all{(name,bytes)->bytes.contentEquals(baseline[name])});data.fill(0)}
 restoreAccess.retireOnCommit=true;refused{restored.restoreBackupValues(values)}
 val reopened=SpaceContext(base,EvidenceAccess(restoreAccess.root,EvidenceCatalog.Owner.PRIMARY));check(reopened.getSharedPreferences("nova_mind_v1",0).getString("primary",null)=="[]");reopened.close()
 val directory=File(restoreAccess.root,"home2");check(directory.renameTo(File(restoreAccess.root,"home2-backup-old")))
 val recovered=SpaceContext(base,EvidenceAccess(restoreAccess.root,EvidenceCatalog.Owner.PRIMARY));check(recovered.getSharedPreferences("nova_mind_v1",0).getString("primary",null)=="[]");recovered.close();backupSpace.close();values.values.forEach{it.fill(0)};bad.values.forEach{it.fill(0)}
 println("PASS: portable allowlist, owner-only notes, credential exclusion, atomic settings restore, validation failure preservation, revocation rollback, interrupted directory recovery")
 val code81Access=EvidenceAccess(File(root,"code81-primary"),EvidenceCatalog.Owner.PRIMARY)
 val attachment=NovaNoteAttachment("attachment-memo","memo.txt","text/plain","SGVsbG8=")
 check(attachment.readBytes().contentEquals("Hello".toByteArray()))
 check(runCatching { NovaNoteAttachment("bad","memo.txt","text/plain","**").readBytes() }.isFailure)
 val note=NovaNote("note-test","Host test","SYNTHETIC_CODE81_PRIVATE_BODY",notebook="Work / Planning",tags="research",attachments=listOf(attachment))
 SpaceContext(base,code81Access).use { owner ->
  val notes=NovaNotesLibrary(owner)
  check(notes.writeDraft(notes.readDraft(),null,note)!=null)
 }
 SpaceContext(base,code81Access).use { owner ->
  val notes=NovaNotesLibrary(owner)
  val draft=notes.readDraft()
  check(draft.note==note)
  check(notes.finishDraft(draft,delete=false)?.notes==listOf(note))
  check(notes.readDraft().note==null)
  val locked=checkNotNull(notes.setNotebookProtected(notes.read(),note.notebook,true))
  check(locked.isProtected(note))
  check(locked.isProtected(note.copy(notebook=" work / PLANNING ")))
  check(!locked.isProtected(note.copy(notebook="Other")))
  check(locked.requiredProtection(note.copy(notebook="Other"))==setOf("work / planning"))
  check(notes.read().protectedNotebooks==setOf("work / planning"))
  val protectedDraft=checkNotNull(notes.writeDraft(notes.readDraft(),note,note.copy(notebook="Other")))
  check(notes.finishDraft(protectedDraft,delete=false)==null)
  checkNotNull(notes.discardDraft(protectedDraft))

  checkNotNull(notes.setNotebookProtected(locked,note.notebook,false))
  val secondAttachment=NovaNoteAttachment("another-file","copy.txt","text/plain","Y29weQ==")
  check(!notes.attachToDraft(note.id,secondAttachment))
  check(!notes.attachToDraft("missing-note",secondAttachment,allowStart=true))
  check(notes.attachToDraft(note.id,secondAttachment,allowStart=true))
  check(notes.readDraft().note?.attachments==listOf(attachment,secondAttachment))
  checkNotNull(notes.discardDraft(notes.readDraft()))
  check(notes.writeDraft(draft,null,note)==null)
  val staleWorking=checkNotNull(notes.writeDraft(notes.readDraft(),note,note.copy(body="older draft")))
  val fresh=note.copy(body="newer saved copy")
  check(notes.save(notes.read(),listOf(fresh))!=null)
  check(notes.finishDraft(staleWorking,delete=false)==null)
  val recoveredCopy=checkNotNull(notes.finishDraft(staleWorking,delete=false,copyId="recovered-copy"))
  check(recoveredCopy.notes.any{it.id=="recovered-copy"&&it.body=="older draft"})
  check(recoveredCopy.notes.any{it==fresh})
  check(notes.save(recoveredCopy,listOf(note))!=null)
  check(NovaTaskLibrary(owner).read().tasks.isEmpty())
  val jan=java.time.LocalDate.of(2027,1,31)
  val first=NovaTask("monthly","Monthly",due=jan,repeat=NovaTaskRepeat.MONTHLY,subtasks=listOf(NovaSubtask("child","Review",true)),noteId=note.id)
  val completed=completeNovaTask(listOf(first),first.id,true)
  val tasks=NovaTaskLibrary(owner)
  check(tasks.save(tasks.read(),completed)!=null)
  check(tasks.read().tasks==completed)
  val feb=completed.single{!it.completed}
  check(feb.subtasks.single().title=="Review" && !feb.subtasks.single().completed)
  check(feb.due==java.time.LocalDate.of(2027,2,28))
  check(completeNovaTask(completeNovaTask(completed,first.id,false),first.id,true)==completed)
  check(completeNovaTask(completed,feb.id,true).single{!it.completed}.due==java.time.LocalDate.of(2027,3,31))
  val zone=java.time.ZoneId.of("Europe/London")
  val day=java.time.LocalDate.of(2027,3,27)
  val event=NovaCalendarEvent("event","Series","",day,java.time.LocalTime.NOON,zone,30,NovaEventRepeat.DAILY,setOf(day.plusDays(1)),noteId=note.id,reminderMinutes=15)
  check(event.occurrencesOn(day.plusDays(1),zone).isEmpty())
  check(event.occurrencesOn(day.plusDays(2),zone).single().start==java.time.Instant.parse("2027-03-29T11:00:00Z"))
  val clipboard=NovaClipboardLibrary(owner)
  val now=java.time.Instant.parse("2027-03-26T12:00:00Z")
  val expired=NovaSnippet("expired","Sample","sample text","",false,false,now.minusSeconds(90_000))
  check(clipboard.save(clipboard.read(now),SnippetRetention.DAY,listOf(expired),now,protectAllCopies=true)?.snippets?.isEmpty()==true)
  check(clipboard.read(now).protectAllCopies)
  val wideText=NovaNote("unicode","Escaped","\u0001".repeat(30_000))
  check(notes.save(notes.read(),listOf(note,wideText))!=null)
  val updatedWide=wideText.copy(title="Edited still within the limit")
  val wideDraft=checkNotNull(notes.writeDraft(notes.readDraft(),wideText,updatedWide))
  check(notes.finishDraft(wideDraft,delete=false)?.notes==listOf(note,updatedWide))
  val clipboardPast=java.time.Instant.ofEpochMilli(java.time.Instant.now().minus(java.time.Duration.ofDays(3)).toEpochMilli())
  val oldClip=NovaSnippet("archive-expired","Expired","SYNTHETIC_EXPIRED_SNIPPET","",false,false,clipboardPast)
  val pinnedClip=oldClip.copy(id="archive-pinned",title="Pinned",text="synthetic pinned",pinned=true)
  check(clipboard.save(clipboard.read(now),SnippetRetention.DAY,listOf(oldClip,pinnedClip),clipboardPast)!=null)
  val legacyZeroDate=NovaTask("iso-year-zero","Legacy date",due=java.time.LocalDate.of(0,1,1))
  val backupTasks=completed.map{it.copy(remindAt=java.time.LocalTime.of(10,0))}+legacyZeroDate
  check(tasks.save(tasks.read(),backupTasks)!=null)
  val calendar=NovaCalendarLibrary(owner)
  val sourceDay=day.plusDays(2)
  val occurrence=event.occurrencesOn(sourceDay,zone).single()
  val replacement=occurrence.detached().copy(firstDate=sourceDay.plusDays(1),title="Moved occurrence")
  val calendarEvents=saveNovaCalendarEvent(listOf(event),replacement)
  check(calendarEvents.size==2 && calendarEvents.count{it.id==replacement.id}==1)
  check(calendarEvents.first().occurrencesOn(sourceDay,zone).isEmpty())
  check(calendarEvents.last().occurrencesOn(sourceDay.plusDays(1),zone).single().event==replacement)
  check(saveNovaCalendarEvent(calendarEvents,replacement)==calendarEvents)
  val restoredSeries=saveNovaCalendarEvent(calendarEvents,event)
  check(restoredSeries==listOf(event))
  check(calendar.save(calendar.read(),calendarEvents)!=null)
  check(owner.getSharedPreferences(NovaCoreApp.FILES.namespace,0).edit().putString("authed-tree","synthetic-device-grant").commit())
  checkNotNull(notes.setNotebookProtected(notes.read(),note.notebook,true))
  val coreArchive=owner.backupValues()
  try {
   val prefixes=NovaCoreAppBackup.namespaces.map{"preferences:$it"}.toSet()
   check(coreArchive.keys.containsAll(prefixes))
   check(uk.co.traynor.privategallery.core.backup.BackupPolicy.readerFor(coreArchive.keys)==2)
   check(uk.co.traynor.privategallery.core.backup.BackupPolicy.readerFor(coreArchive.keys-prefixes)==1)
   check(coreArchive.values.none { it.toString(Charsets.ISO_8859_1).contains("SYNTHETIC_EXPIRED_SNIPPET") })
   check(owner.getSharedPreferences(NovaCoreApp.CLIPBOARD.namespace,0).getString("library","")!!.contains(oldClip.text))
   check("preferences:${NovaCoreApp.FILES.namespace}" !in coreArchive)
   val restoredCore=EvidenceAccess(File(root,"code81-restore"),EvidenceCatalog.Owner.PRIMARY)
   SpaceContext(base,restoredCore).use { target ->
    target.restoreBackupValues(coreArchive)
    check(NovaNotesLibrary(target).read().notes==listOf(note,updatedWide))
    check(NovaNotesLibrary(target).read().isProtected(note))
    check(NovaTaskLibrary(target).read().tasks==backupTasks)
    check(NovaCalendarLibrary(target).read().events==calendarEvents)
    val restoredSnippets=NovaClipboardLibrary(target).read(now)
    check(restoredSnippets.protectAllCopies && restoredSnippets.snippets==listOf(pinnedClip))
    check(target.getSharedPreferences(NovaCoreApp.FILES.namespace,0).all.isEmpty())
    target.restoreBackupValues(coreArchive.filterKeys { it !in prefixes })
    check(NovaNotesLibrary(target).read().notes==listOf(note,updatedWide))
    val invalid=stringRecord("forbidden","synthetic")
    check(runCatching {
     target.restoreBackupValues(mapOf("preferences:${NovaCoreApp.NOTES.namespace}" to invalid))
    }.isFailure)
    invalid.fill(0)
    check(NovaNotesLibrary(target).read().notes==listOf(note,updatedWide))
   }
   val deniedCore=EvidenceAccess(File(root,"code81-denied-restore"),EvidenceCatalog.Owner.HIDDEN)
   SpaceContext(base,deniedCore).use { target ->
    check(runCatching {
     BackupPolicy.requireOwner(owner.spaceId,target.spaceId)
     target.restoreBackupValues(coreArchive)
    }.exceptionOrNull() is IllegalArgumentException)
    check(target.backupValues().keys.none { it in prefixes })
   }
  } finally { coreArchive.values.forEach{it.fill(0)} }
  val prefs=owner.getSharedPreferences("nova-core-notes-v1",0)
  check(prefs.edit().putString("editor","invalid JSON").commit())
  check(runCatching { notes.readDraft() }.isFailure)
  check(notes.read().notes==listOf(note,updatedWide))
 }
 check(code81Access.root.walkTopDown().filter{it.isFile}.none{it.readBytes().toString(Charsets.ISO_8859_1).contains(note.body)})
 val hiddenCoreAccess=EvidenceAccess(File(root,"hidden-core-apps"),EvidenceCatalog.Owner.HIDDEN)
 val hiddenDraft=note.copy(body="SYNTHETIC_HIDDEN_ONLY_NOTE")
 SpaceContext(base,hiddenCoreAccess).use { hiddenOwner ->
  val notes=NovaNotesLibrary(hiddenOwner)
  check(notes.read().notes.isEmpty())
  check(notes.save(notes.read(),listOf(hiddenDraft))!=null)
  val hiddenArchive=hiddenOwner.backupValues()
  try {
   check("preferences:${NovaCoreApp.NOTES.namespace}" in hiddenArchive)
   check(BackupPolicy.readerFor(hiddenArchive.keys,hiddenOwner.spaceId)==4)
   val hiddenRestore=EvidenceAccess(File(root,"hidden-core-restore"),EvidenceCatalog.Owner.HIDDEN)
   SpaceContext(base,hiddenRestore).use { target ->
    BackupPolicy.requireOwner(hiddenOwner.spaceId,target.spaceId)
    target.restoreBackupValues(hiddenArchive)
    check(NovaNotesLibrary(target).read().notes==listOf(hiddenDraft))
   }
   SpaceContext(base,code81Access).use { target ->
    check(runCatching {
     BackupPolicy.requireOwner(hiddenOwner.spaceId,target.spaceId)
     target.restoreBackupValues(hiddenArchive)
    }.exceptionOrNull() is IllegalArgumentException)
    check(NovaNotesLibrary(target).read().notes.none { it.body==hiddenDraft.body })
   }
  } finally { hiddenArchive.values.forEach{it.fill(0)} }
 }
 check(hiddenCoreAccess.root.walkTopDown().filter{it.isFile}.none{it.readBytes().toString(Charsets.ISO_8859_1).contains(hiddenDraft.body)})
 SpaceContext(base,code81Access).use { owner ->
  check(NovaNotesLibrary(owner).read().notes.none { it.body==hiddenDraft.body })
 }
 SpaceContext(base,hiddenCoreAccess).use { hiddenOwner ->
  val notes=NovaNotesLibrary(hiddenOwner)
  check(notes.read().notes==listOf(hiddenDraft))
  hiddenCoreAccess.retire()
  check(runCatching{notes.read()}.isFailure)
 }
 // Real denial-only adapter and store, under the same synthetic vault authority fixture.
 val denialRoot=File(root,"denial-fixture").apply{mkdirs()}
 val denialPrimary=EvidenceAccess(File(denialRoot,"primary"),EvidenceCatalog.Owner.PRIMARY)
 val denialHidden=EvidenceAccess(File(denialRoot,"hidden"),EvidenceCatalog.Owner.HIDDEN)
 fun <T> offMain(action:()->T):T {
  val work=java.util.concurrent.FutureTask<T>{action()};Thread(work).start()
  return work.get()
 }
 SpaceContext(base,denialPrimary).use { primary ->
  SpaceContext(base,denialHidden).use { hiddenOwner ->
   primary.taskAssistantDenialReview().use { review ->
    check(offMain{review.status()}==Status.UNAVAILABLE_DENY)
    check(offMain{review.recordExplicitDeny()}==Status.RECORDED_DENY)
    check(offMain{review.status()}==Status.RECORDED_DENY)
    hiddenOwner.taskAssistantDenialReview().use { hiddenReview ->
     check(offMain{hiddenReview.status()}==Status.UNAVAILABLE_DENY)
    }
    check(primary.backupValues().keys.none{it.contains("denial")})
    denialPrimary.retire()
    check(offMain{review.status()}==Status.UNAVAILABLE_DENY)
    check(runCatching{offMain{review.recordExplicitDeny()}}.isFailure)
   }
  }
 }
 val reopenedDenial=EvidenceAccess(File(denialRoot,"primary"),EvidenceCatalog.Owner.PRIMARY)
 SpaceContext(base,reopenedDenial).use { owner ->
  owner.taskAssistantDenialReview().use { review ->
   check(offMain{review.status()}==Status.RECORDED_DENY)
   review.close()
   check(offMain{review.status()}==Status.UNAVAILABLE_DENY)
  }
 }
 check(denialPrimary.acquired==denialPrimary.closed)
 check(reopenedDenial.acquired==reopenedDenial.closed)
 println("PASS: authenticated Tasks denial recording, owner separation, retirement, and reopen")
 println("PASS: Hidden Notes use separate encrypted records, restore only in Hidden, and retire with Hidden authority")
 println("PASS: Code 81 draft recovery, atomic save, stale writes, corruption and owner isolation, recurrence, retention and scoped backup restore")
 root.deleteRecursively();println("PASS: encrypted types, copies, merge, listeners, owner/name AAD, corruption preservation, wallpaper, commit revocation, stale handles, lease closure")
}
""")
production=[root/'app/src/main/java/uk/co/traynor/privategallery/home2/CalculatorData.kt',root/'app/src/main/java/uk/co/traynor/privategallery/home2/ArcadeData.kt',root/'app/src/main/java/uk/co/traynor/privategallery/core/backup/PortablePreferenceSchema.kt',
    root/'app/src/main/java/uk/co/traynor/privategallery/core/backup/SettingsDirectoryTransaction.kt',root/'app/src/main/java/uk/co/traynor/privategallery/core/backup/BackupPolicy.kt',root/'app/src/main/java/uk/co/traynor/privategallery/core/backup/PortableWidgets.kt',root/'app/src/main/java/uk/co/traynor/privategallery/core/crypto/VaultCipher.kt',root/'app/src/main/java/uk/co/traynor/privategallery/core/home2/SpacePreferences.kt']
code81_sources = root/'app/src/main/java/uk/co/traynor/privategallery'
production += [code81_sources/'core/home2/NovaCoreAppDocuments.kt',code81_sources/'novaos2/HealthRecords.kt',
    code81_sources/'core/permissions/TaskAssistantDenialReview.kt',code81_sources/'core/permissions/CapabilityDenialPersistence.kt']
# Compile the exact enum declarations without importing the Compose dashboard.
workspace = (code81_sources/'home2/PrivateWorkspaceDashboard.kt').read_text()
enums = work/'WorkspaceAppearanceEnums.kt'
declarations = re.findall(
    r"(?ms)^internal enum class PrivateWorkspace(?:Layout|Tone)\b[^\n]*\{.*?^}", workspace,
)
assert len(declarations) == 2, "Workspace appearance enum declarations changed"
enums.write_text("package uk.co.traynor.privategallery.home2\n" + "\n".join(declarations) + "\n")
production.append(enums)
production += [code81_sources/'home2'/name for name in (
    'NovaNotesLibrary.kt', 'NovaTaskLibrary.kt', 'NovaCalendarLibrary.kt', 'NovaClipboardLibrary.kt',
)]
args=[str(jdk/'java'),'-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',classpath,'-d',str(out),str(compose),str(kt),*[str(x) for x in production]]
subprocess.run(args,check=True)
subprocess.run([str(jdk/'java'),'-cp',classpath,'uk.co.traynor.privategallery.core.home2.ChecksKt',str(work/'data')],check=True)
shutil.rmtree(work)
