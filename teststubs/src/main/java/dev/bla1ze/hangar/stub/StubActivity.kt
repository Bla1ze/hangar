package dev.bla1ze.hangar.stub

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/** A blank stand-in, so Hangar has something real to launch. */
class StubActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "${getString(R.string.stub_label)}\n(Hangar test stand-in)"
            textSize = 28f
            gravity = Gravity.CENTER
        })
    }
}
