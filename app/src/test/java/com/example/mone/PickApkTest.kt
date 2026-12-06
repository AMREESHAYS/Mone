package com.example.mone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickApkTest {
    private val split = listOf("Mone-v1.2.1-universal.apk", "Mone-v1.2.1-arm64-v8a.apk", "notes.txt")

    @Test fun phoneGetsItsOwnApk() = assertEquals(1, AppUpdater.pickApk(split, listOf("arm64-v8a", "armeabi-v7a", "armeabi")))

    @Test fun otherDevicesGetUniversal() = assertEquals(0, AppUpdater.pickApk(split, listOf("x86_64", "x86")))

    @Test fun x86DoesNotMatchX86_64() =
        assertEquals(0, AppUpdater.pickApk(listOf("Mone-universal.apk", "Mone-x86_64.apk"), listOf("x86")))

    @Test fun singleApkReleasesStillWork() = assertEquals(0, AppUpdater.pickApk(listOf("Mone-v1.2.0.apk"), listOf("arm64-v8a")))

    @Test fun neverAnotherAbisApk() = assertNull(AppUpdater.pickApk(listOf("Mone-v2-arm64-v8a.apk"), listOf("x86_64")))
}
