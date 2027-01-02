package dev.shelf.app

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Set by the open reader. +1 means forward in reading order. */
object VolumeKeys { var turn: ((Int) -> Unit)? = null }

@Composable
fun VolumePaging(onTurn: (Int) -> Unit) {
    val latest by rememberUpdatedState(onTurn)
    DisposableEffect(Unit) {
        VolumeKeys.turn = { latest(it) }
        onDispose { VolumeKeys.turn = null }
    }
}

/** Night filter and screen rotation, remembered between books. */
class ReaderLook(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("reader_look", 0)
    var dim by mutableStateOf(prefs.getFloat("dim", 0f))
    var warm by mutableStateOf(prefs.getBoolean("warm", false))
    var rotation by mutableStateOf(prefs.getInt("rotation", 0))
    var spread by mutableStateOf(prefs.getBoolean("spread", true))
    fun save() = prefs.edit().putBoolean("spread", spread).putFloat("dim", dim).putBoolean("warm", warm).putInt("rotation", rotation).apply()
}

val LocalLook = staticCompositionLocalOf<ReaderLook> { error("no reader look") }

/** Draws the filter over the page. Plain boxes do not block touches. */
@Composable
fun NightOverlay() {
    val look = LocalLook.current
    if (look.warm) Box(Modifier.fillMaxSize().background(Color(0x30FF8A00)))
    if (look.dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = look.dim)))
}

@Composable
fun RotationLock() {
    val activity = LocalContext.current as? Activity ?: return
    val rotation = LocalLook.current.rotation
    DisposableEffect(rotation) {
        activity.requestedOrientation = when (rotation) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

/** Bookmark, night filter and rotation buttons. A mark is a page (or chapter) and a scroll position. */
@Composable
fun ReaderTools(bookId: Long, page: Int, position: () -> Float, isBook: Boolean, onJump: (Int, Float) -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("bookmarks", 0)
    val key = bookId.toString()
    var marks by remember { mutableStateOf(prefs.getStringSet(key, emptySet())!!.toSet()) }
    var list by remember { mutableStateOf(false) }
    var night by remember { mutableStateOf(false) }
    val look = LocalLook.current
    fun update(new: Set<String>) {
        marks = new
        prefs.edit().putStringSet(key, new).apply()
    }

    @Composable
    fun label(mark: String): String {
        val (p, r) = mark.split(":")
        val n = p.toInt() + 1
        return if (isBook) stringResource(R.string.mark_chapter, n, (r.toFloat() * 100).toInt())
        else stringResource(R.string.mark_page, n)
    }

    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { update(marks + "$page:${position()}") }) { Text(stringResource(R.string.mark_add), color = Color.White) }
        TextButton(onClick = { list = true }) { Text(stringResource(R.string.marks, marks.size), color = Color.White) }
        TextButton(onClick = { night = true }) { Text(stringResource(R.string.night), color = Color.White) }
        TextButton(onClick = { look.rotation = (look.rotation + 1) % 3; look.save() }) {
            val name = when (look.rotation) {
                1 -> R.string.rotate_portrait
                2 -> R.string.rotate_landscape
                else -> R.string.rotate_auto
            }
            Text(stringResource(name), color = Color.White)
        }
    }

    if (list) AlertDialog(
        onDismissRequest = { list = false },
        title = { Text(stringResource(R.string.marks, marks.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                marks.sortedWith(compareBy({ it.substringBefore(":").toInt() }, { it.substringAfter(":").toFloat() })).forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            label(m),
                            Modifier.weight(1f).clickable {
                                list = false
                                onJump(m.substringBefore(":").toInt(), m.substringAfter(":").toFloat())
                            }.padding(vertical = 12.dp),
                        )
                        TextButton(onClick = { update(marks - m) }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { list = false }) { Text(stringResource(R.string.close)) } },
    )
    if (night) AlertDialog(
        onDismissRequest = { night = false },
        title = { Text(stringResource(R.string.night)) },
        text = {
            Column {
                Text(stringResource(R.string.dim))
                Slider(value = look.dim, onValueChange = { look.dim = it }, onValueChangeFinished = { look.save() }, valueRange = 0f..0.7f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.warm), Modifier.weight(1f))
                    Switch(checked = look.warm, onCheckedChange = { look.warm = it; look.save() })
                }
            }
        },
        confirmButton = { TextButton(onClick = { night = false }) { Text(stringResource(R.string.close)) } },
    )
}
