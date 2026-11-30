package com.sudosoc.sudoplay.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Pictures chosen for playlists: filesDir/playlist_covers/<id>.jpg. A playlist without one shows its songs' covers. */
object PlaylistCovers {
    const val FOLDER = "playlist_covers"
    var version by mutableIntStateOf(0); private set

    fun file(ctx: Context, id: String) = File(File(ctx.filesDir, FOLDER), id.replace(Regex("[^A-Za-z0-9-]"), "_") + ".jpg")

    /** Keeps the middle square, at most 600 px. */
    fun save(ctx: Context, id: String, picture: Bitmap) {
        val side = minOf(picture.width, picture.height)
        var square = Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
        if (side > 600) square = Bitmap.createScaledBitmap(square, 600, 600, true)
        val f = file(ctx, id)
        f.parentFile?.mkdirs()
        f.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        version++
    }

    fun reset(ctx: Context, id: String) { file(ctx, id).delete(); version++ }
}
