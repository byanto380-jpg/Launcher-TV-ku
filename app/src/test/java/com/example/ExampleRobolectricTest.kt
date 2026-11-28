package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.WallpaperPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches NovaTV`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NovaTV", appName)
    }

    @Test
    fun `builtin wallpaper presets include custom option when path exists`() {
        val withoutCustom = WallpaperPresets.buildOptions(null)
        val withCustom = WallpaperPresets.buildOptions("/data/user/0/app/files/custom.jpg")

        assertEquals(6, withoutCustom.size)
        assertEquals(7, withCustom.size)
        assertTrue(withCustom.any { it.id == WallpaperPresets.ID_CUSTOM })
    }
}
