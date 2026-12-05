package com.yenaly.han1meviewer.ui.activity

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import com.yenaly.han1meviewer.base.BaseActivity
import com.yenaly.han1meviewer.ui.account.screen.login.ManualInputCookiesScreen
import com.yenaly.han1meviewer.ui.theme.HanimeTheme
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.net.CookieString
import com.yenaly.han1meviewer.util.net.toLogString
import dagger.hilt.android.AndroidEntryPoint

private const val TAG = "ManualInputCookies"

@AndroidEntryPoint
class ManualInputCookiesActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HAnalytics.logScreenView("ManualInputCookies", "ManualInputCookiesActivity")
        setContent {
            HanimeTheme {
                ManualInputCookiesScreen(
                    onBack = { finish() },
                    onCookieScanned = { scannedCookie ->
                        Log.i(TAG, "手动输入: ${CookieString(scannedCookie).toLogString()}")
                        val resultIntent = Intent().apply {
                            putExtra("cookie", scannedCookie)
                        }
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    },
                )
            }
        }
    }
}
