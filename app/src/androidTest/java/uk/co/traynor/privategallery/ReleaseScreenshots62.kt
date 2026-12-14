package uk.co.traynor.privategallery
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Synthetic fixture content only; no credential/recovery-input screenshots. */
internal object ReleaseScreenshots62 {
 fun assertHeadingContrast(node: SemanticsNodeInteraction, skipLeadingFraction: Float = 0f) {
  val pixels = node.captureToImage().toPixelMap()
  var readablePixels = 0
  for (y in 0 until pixels.height) {
   val background = pixels[pixels.width - 2, y].luminance().toDouble()
   for (x in (pixels.width * skipLeadingFraction).toInt() until pixels.width - 2) {
    val foreground = pixels[x, y].luminance().toDouble()
    if ((maxOf(foreground, background) + .05) / (minOf(foreground, background) + .05) >= 4.5) readablePixels++
   }
  }
  check(readablePixels >= 24) { "The rendered heading does not reach 4.5:1 contrast against its surface." }
 }
 fun capture(node:SemanticsNodeInteraction,name:String){
  require(name.matches(Regex("[a-z0-9-]+")))
  val instrumentation=InstrumentationRegistry.getInstrumentation();val path=InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
  val root=File(path?:instrumentation.targetContext.getExternalFilesDir(null)!!.path,"nova62-visuals").apply{mkdirs()}
  val image=node.captureToImage().asAndroidBitmap();File(root,"$name.png").outputStream().use{check(image.compress(Bitmap.CompressFormat.PNG,100,it))}
 }
}
