package com.example.hydroremind

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val logo = findViewById<ImageView>(R.id.iv_splash_logo)
        val wave1 = findViewById<View>(R.id.wave_1)
        val wave2 = findViewById<View>(R.id.wave_2)
        val wave3 = findViewById<View>(R.id.wave_3)
        val title = findViewById<TextView>(R.id.tv_splash_title)
        val tagline = findViewById<TextView>(R.id.tv_splash_tagline)

        // 1. Water drop falls into center with subtle bounce
        logo.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(550)
            .setInterpolator(OvershootInterpolator(0.9f))
            .withEndAction {
                // 2. Staggered expanding water waves
                animateWave(wave1, 0L, 2.8f)
                animateWave(wave2, 220L, 3.4f)
                animateWave(wave3, 440L, 4.0f)

                // 3. Fade in title & tagline
                title.animate().alpha(1f).setDuration(450).start()
                tagline.animate().alpha(1f).setStartDelay(150).setDuration(450).start()
            }
            .start()

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }, 2100)
    }

    private fun animateWave(view: View, delayMs: Long, targetScale: Float) {
        view.scaleX = 0.8f
        view.scaleY = 0.8f
        view.alpha = 0.85f
        view.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .alpha(0f)
            .setStartDelay(delayMs)
            .setDuration(1100)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }
}
