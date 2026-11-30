package com.sudosoc.sudoplay

import android.Manifest
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sudosoc.sudoplay.online.OnlineItem
import com.sudosoc.sudoplay.online.OnlineKind
import com.sudosoc.sudoplay.online.TitleKey
import org.junit.Test
import org.junit.runner.RunWith

/** On a real Android (emulator in CI): the things a computer-only test cannot see, such as Android's stricter regular expressions. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    // answered up front, so the permission question does not cover the screen under test
    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        *if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
    )

    @Test fun appOpensAndStaysOpen() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            Thread.sleep(4000)
            s.onActivity { check(!it.isFinishing) }
            s.recreate()
            Thread.sleep(2000)
            s.onActivity { check(!it.isFinishing) }
        }
    }

    @Test fun searchResultTitlesCanBeMatched() {
        listOf("Song (Official Video) [HD] {lyrics}", "أغنية - الفنان | Topic").forEach { TitleKey.of(it) }
        OnlineItem(OnlineKind.YouTube, "t", "a", null, 1, "https://www.youtube.com/watch?v=x").key
    }
}
