package cz.antiscrol.fakeyoutube

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView

/** Stands in for an app for e-mails and reports what it was asked to send. */
class FakeMail : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContentView(TextView(this).apply { this.text = text; setPadding(40, 200, 40, 0) })
        Log.i("FakeMail", "to=${intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.joinToString()} subject=${intent.getStringExtra(Intent.EXTRA_SUBJECT)}")
        Log.i("FakeMail", "first=${text.lines().first()} log=${"Rules(" in text} phone=${"Android" in text}")
    }
}
