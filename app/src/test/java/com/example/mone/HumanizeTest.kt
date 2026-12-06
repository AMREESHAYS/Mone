package com.example.mone

import org.junit.Assert.assertEquals
import org.junit.Test

class HumanizeTest {
    private fun msg(raw: String, loggedIn: Boolean = false) = Downloader.humanize(raw, loggedIn)

    @Test fun httpErrorsAreNotReportedAsNetworkErrors() {
        assertEquals(R.string.err_unavailable, msg("ERROR: [generic] Unable to download webpage: HTTP Error 404: Not Found"))
        assertEquals(R.string.err_rate_limited, msg("ERROR: [generic] Unable to download webpage: HTTP Error 429: Too Many Requests"))
        assertEquals(R.string.err_rate_limited, msg("ERROR: [generic] Unable to download webpage: HTTP Error 403: Forbidden"))
    }

    @Test fun realNetworkErrors() {
        assertEquals(R.string.err_network, msg("Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"))
    }

    @Test fun instagramLoginDependsOnSession() {
        val raw = "ERROR: [Instagram] abc: Instagram sent an empty media response. Use --cookies"
        assertEquals(R.string.err_instagram_login, msg(raw, loggedIn = false))
        assertEquals(R.string.err_instagram_expired, msg(raw, loggedIn = true))
    }

    @Test fun impersonationBlock() {
        assertEquals(
            R.string.err_blocked,
            msg("ERROR: [dailymotion] x7tgad0: The extractor is attempting impersonation, but none of these impersonate targets are available: firefox."),
        )
    }

    @Test fun unknownErrorIsTrimmedNotDumped() {
        val raw = "ERROR: something odd happened\nTraceback (most recent call last):\n  File x"
        assertEquals(R.string.err_with_detail, msg(raw))
        assertEquals("something odd happened", Downloader.errorDetail(raw))
        assertEquals(
            "[twitter] 1: No video could be found in this tweet",
            Downloader.errorDetail("DownloadError: ERROR: [twitter] 1: No video could be found in this tweet"),
        )
    }
}
