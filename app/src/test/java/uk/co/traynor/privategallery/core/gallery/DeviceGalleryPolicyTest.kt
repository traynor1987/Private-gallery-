package uk.co.traynor.privategallery.core.gallery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceGalleryPolicyTest {
    @Test fun `any granted media category permits browsing`() {
        assertTrue(DeviceGalleryPolicy.canBrowse(imagesGranted = true, videosGranted = false, selectedGranted = false))
        assertTrue(DeviceGalleryPolicy.canBrowse(imagesGranted = false, videosGranted = false, selectedGranted = true))
    }

    @Test fun `no media grant keeps browsing unavailable`() {
        assertFalse(DeviceGalleryPolicy.canBrowse(imagesGranted = false, videosGranted = false, selectedGranted = false))
    }
    @Test fun selectedAccessRechecksEvenWithUnchangedGrantBits() {
        val limited=DeviceGalleryGrantState(false,false,true)
        val mixed=DeviceGalleryGrantState(true,false,true)
        val full=DeviceGalleryGrantState(true,true,true)
        assertTrue(DeviceGalleryPolicy.needsNewPresentation(limited,limited,true))
        assertTrue(DeviceGalleryPolicy.needsNewPresentation(mixed,mixed,true))
        assertFalse(DeviceGalleryPolicy.needsNewPresentation(limited,limited,false))
        assertFalse(DeviceGalleryPolicy.needsNewPresentation(full,full,true))
    }

    @Test fun changedMediaCategoriesAlwaysRetirePreviousPresentation() {
        val images=DeviceGalleryGrantState(true,false,false)
        val videos=DeviceGalleryGrantState(false,true,false)
        val none=DeviceGalleryGrantState(false,false,false)
        assertTrue(DeviceGalleryPolicy.needsNewPresentation(null,images,false))
        assertTrue(DeviceGalleryPolicy.needsNewPresentation(images,videos,false))
        assertTrue(DeviceGalleryPolicy.needsNewPresentation(images,none,false))
        assertFalse(DeviceGalleryPolicy.needsNewPresentation(images,images,true))
        assertFalse(DeviceGalleryPolicy.needsNewPresentation(none,none,true))
    }
}
