package io.github.iufb.reach.ai

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** AI-синглтоны для мест без своей вьюмодели (Composer, пузыри). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AiEntryPoint {
    fun onDeviceAi(): OnDeviceAi
    fun transcriber(): Transcriber
    fun aiSettings(): AiSettings
}

fun aiEntryPoint(context: Context): AiEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, AiEntryPoint::class.java)

@Composable
fun rememberAiEntryPoint(): AiEntryPoint {
    val context = LocalContext.current
    return remember(context) { aiEntryPoint(context) }
}
