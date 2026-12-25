package com.maek0s.saveideas.sync

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import com.maek0s.saveideas.MainActivity
import com.maek0s.saveideas.SaveIdeasApplication

/** Where the browser comes back after signing in. It shows nothing: it hands the link over and returns to the notebook. */
class AuthCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.dataString
        // The code must not stay in this activity.
        intent = Intent()
        if ((application as SaveIdeasApplication).receiveAuthCallback(link)) showNotebook()
        finish()
    }

    /** Brings the notebook back as it was, with its open editor; only opens it when it is not there. */
    private fun showNotebook() {
        val tasks = getSystemService(ActivityManager::class.java).appTasks
        val notebook = tasks.find { it.taskInfo.baseActivity?.className == MainActivity::class.java.name }
        if (notebook != null) {
            notebook.moveToFront()
        } else {
            // Like the launcher, so that its icon finds this same task later.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
