package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import com.quadrant.core.assist.Brain

/** Quado's model as the shared code wants it: the one bundled with the app, on this phone. */
class DeviceBrain(private val context: Context) : Brain {
    override val ready: Boolean get() = LocalModel.isReady(context)
    override suspend fun answer(prompt: String): String = LocalModel.generate(context, prompt)
}
