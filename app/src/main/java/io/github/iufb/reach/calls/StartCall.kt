package io.github.iufb.reach.calls

import io.github.iufb.reach.ui.components.LocalToasts
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.iufb.reach.R

/**
 * Позвонить пользователю: сначала разрешения — микрофон (без него tgcalls не запустить), для [video] ещё камера, —
 * потом звонок и [onStarted], обычно переход на экран звонка. Общее для профиля, шапки чата и «перезвонить»
 * в истории (#409, #412, #411). Камеру не дали — видеозвонок начнётся с выключенной камерой.
 */
@Composable
fun rememberStartCall(onStarted: () -> Unit, video: Boolean = false, viewModel: CallViewModel = hiltViewModel()): (userId: Long) -> Unit {
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val started by rememberUpdatedState(onStarted)
    var pending by rememberSaveable { mutableStateOf<Long?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val userId = pending
        pending = null
        if (userId == null) return@rememberLauncherForActivityResult
        if (result[Manifest.permission.RECORD_AUDIO] == false || !context.granted(Manifest.permission.RECORD_AUDIO)) {
            toasts.show(context.getString(R.string.call_mic_permission), R.drawable.ic_mic)
            return@rememberLauncherForActivityResult
        }
        val camera = video && context.granted(Manifest.permission.CAMERA)
        if (video && !camera) toasts.show(context.getString(R.string.call_camera_permission), R.drawable.ic_camera)
        viewModel.startCall(userId, video = camera)
        started()
    }
    return remember(viewModel, permissions, video) {
        { userId ->
            val needed = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { video })
                .filterNot(context::granted)
            if (needed.isEmpty()) {
                viewModel.startCall(userId, video)
                started()
            } else {
                pending = userId
                permissions.launch(needed.toTypedArray())
            }
        }
    }
}

internal fun Context.granted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
