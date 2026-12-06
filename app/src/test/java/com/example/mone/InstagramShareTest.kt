package com.example.mone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramShareTest {
    @Test fun redirectToReelIsUsedWithoutTrackingQuery() {
        assertEquals(
            "https://www.instagram.com/reel/DgOx-LSItVp/",
            Downloader.instagramPostUrl("https://www.instagram.com/reel/DgOx-LSItVp/?hvrq=bGppNHBudWVqdjQ1"),
        )
        assertEquals("https://www.instagram.com/p/Abc_12/", Downloader.instagramPostUrl("https://www.instagram.com/p/Abc_12/"))
    }

    @Test fun onlyInstagramExtractionErrorsRetryWithoutLogin() {
        assertTrue(Downloader.instagramFailed("ERROR: [Instagram] DgOx-LSItVp: Video info extraction failed: HTTP Error 400: Bad Request"))
        assertFalse(Downloader.instagramFailed("ERROR: [Instagram] x: Requested format is not available. Use --list-formats"))
        assertFalse(Downloader.instagramFailed("ERROR: [twitter] 1: No video could be found in this tweet"))
        assertFalse(Downloader.instagramFailed(""))
    }

    @Test fun loginOrForeignRedirectsAreIgnored() {
        assertNull(Downloader.instagramPostUrl("https://www.instagram.com/auth_platform/logged_in_redirect/?next=x"))
        assertNull(Downloader.instagramPostUrl("https://www.instagram.com/accounts/login/"))
        assertNull(Downloader.instagramPostUrl("https://evil.example/reel/abc/"))
        assertNull(Downloader.instagramPostUrl(null))
    }
}
