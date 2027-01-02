package io.creies.keel

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.creies.keel.proof.measureNative
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeTest {
    @Test
    fun theSameRustAnswersInsideTheApp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        Log.i("KeelProof", measureNative(app.filesDir.resolve("proof")))
    }
}
