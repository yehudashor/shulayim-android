package io.github.yehudashor.shulayim

import android.app.Application
import io.github.yehudashor.shulayim.data.ShulayimRepository

class ShulayimApplication : Application() {
    val repository: ShulayimRepository by lazy { ShulayimRepository(this) }
}
