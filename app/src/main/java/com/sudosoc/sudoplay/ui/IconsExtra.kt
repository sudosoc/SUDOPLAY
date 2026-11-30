package com.sudosoc.sudoplay.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.sharp.*
import androidx.compose.material.icons.twotone.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** Same style switching as [I], for the icons added later. */
@Composable
private fun styled(r: ImageVector, f: ImageVector, o: ImageVector, s: ImageVector, tt: ImageVector): ImageVector = when (LocalIconStyle.current) {
    IconStyle.Rounded -> r
    IconStyle.Filled -> f
    IconStyle.Outlined -> o
    IconStyle.Sharp -> s
    IconStyle.TwoTone -> tt
    IconStyle.Ink -> restyle(s, IconStyle.Ink)
    else -> restyle(r, LocalIconStyle.current)
}

val I.Share: ImageVector @Composable get() = styled(Icons.Rounded.Share, Icons.Filled.Share, Icons.Outlined.Share, Icons.Sharp.Share, Icons.TwoTone.Share)
val I.Info: ImageVector @Composable get() = styled(Icons.Rounded.Info, Icons.Filled.Info, Icons.Outlined.Info, Icons.Sharp.Info, Icons.TwoTone.Info)
val I.Movie: ImageVector @Composable get() = styled(Icons.Rounded.Movie, Icons.Filled.Movie, Icons.Outlined.Movie, Icons.Sharp.Movie, Icons.TwoTone.Movie)
val I.Wifi: ImageVector @Composable get() = styled(Icons.Rounded.Wifi, Icons.Filled.Wifi, Icons.Outlined.Wifi, Icons.Sharp.Wifi, Icons.TwoTone.Wifi)
val I.CloudOff: ImageVector @Composable get() = styled(Icons.Rounded.CloudOff, Icons.Filled.CloudOff, Icons.Outlined.CloudOff, Icons.Sharp.CloudOff, Icons.TwoTone.CloudOff)
val I.Undo: ImageVector @Composable get() = styled(Icons.Rounded.Undo, Icons.Filled.Undo, Icons.Outlined.Undo, Icons.Sharp.Undo, Icons.TwoTone.Undo)
val I.DragHandle: ImageVector @Composable get() = styled(Icons.Rounded.DragHandle, Icons.Filled.DragHandle, Icons.Outlined.DragHandle, Icons.Sharp.DragHandle, Icons.TwoTone.DragHandle)
val I.Queue: ImageVector @Composable get() = styled(Icons.Rounded.Queue, Icons.Filled.Queue, Icons.Outlined.Queue, Icons.Sharp.Queue, Icons.TwoTone.Queue)
val I.PlaylistPlay: ImageVector @Composable get() = styled(Icons.Rounded.PlaylistPlay, Icons.Filled.PlaylistPlay, Icons.Outlined.PlaylistPlay, Icons.Sharp.PlaylistPlay, Icons.TwoTone.PlaylistPlay)
val I.PlaylistRemove: ImageVector @Composable get() = styled(Icons.Rounded.PlaylistRemove, Icons.Filled.PlaylistRemove, Icons.Outlined.PlaylistRemove, Icons.Sharp.PlaylistRemove, Icons.TwoTone.PlaylistRemove)
val I.ContentCut: ImageVector @Composable get() = styled(Icons.Rounded.ContentCut, Icons.Filled.ContentCut, Icons.Outlined.ContentCut, Icons.Sharp.ContentCut, Icons.TwoTone.ContentCut)
val I.Notifications: ImageVector @Composable get() = styled(Icons.Rounded.Notifications, Icons.Filled.Notifications, Icons.Outlined.Notifications, Icons.Sharp.Notifications, Icons.TwoTone.Notifications)
val I.Redo: ImageVector @Composable get() = styled(Icons.Rounded.Redo, Icons.Filled.Redo, Icons.Outlined.Redo, Icons.Sharp.Redo, Icons.TwoTone.Redo)
val I.ZoomIn: ImageVector @Composable get() = styled(Icons.Rounded.ZoomIn, Icons.Filled.ZoomIn, Icons.Outlined.ZoomIn, Icons.Sharp.ZoomIn, Icons.TwoTone.ZoomIn)
val I.ZoomOut: ImageVector @Composable get() = styled(Icons.Rounded.ZoomOut, Icons.Filled.ZoomOut, Icons.Outlined.ZoomOut, Icons.Sharp.ZoomOut, Icons.TwoTone.ZoomOut)
val I.FitScreen: ImageVector @Composable get() = styled(Icons.Rounded.FitScreen, Icons.Filled.FitScreen, Icons.Outlined.FitScreen, Icons.Sharp.FitScreen, Icons.TwoTone.FitScreen)
val I.Replay5: ImageVector @Composable get() = styled(Icons.Rounded.Replay5, Icons.Filled.Replay5, Icons.Outlined.Replay5, Icons.Sharp.Replay5, Icons.TwoTone.Replay5)
val I.Forward5: ImageVector @Composable get() = styled(Icons.Rounded.Forward5, Icons.Filled.Forward5, Icons.Outlined.Forward5, Icons.Sharp.Forward5, Icons.TwoTone.Forward5)
val I.Replay10: ImageVector @Composable get() = styled(Icons.Rounded.Replay10, Icons.Filled.Replay10, Icons.Outlined.Replay10, Icons.Sharp.Replay10, Icons.TwoTone.Replay10)
val I.Forward10: ImageVector @Composable get() = styled(Icons.Rounded.Forward10, Icons.Filled.Forward10, Icons.Outlined.Forward10, Icons.Sharp.Forward10, Icons.TwoTone.Forward10)
val I.KeyboardTab: ImageVector @Composable get() = styled(Icons.Rounded.KeyboardTab, Icons.Filled.KeyboardTab, Icons.Outlined.KeyboardTab, Icons.Sharp.KeyboardTab, Icons.TwoTone.KeyboardTab)
val I.OpenInNew: ImageVector @Composable get() = styled(Icons.Rounded.OpenInNew, Icons.Filled.OpenInNew, Icons.Outlined.OpenInNew, Icons.Sharp.OpenInNew, Icons.TwoTone.OpenInNew)
val I.SaveAlt: ImageVector @Composable get() = styled(Icons.Rounded.SaveAlt, Icons.Filled.SaveAlt, Icons.Outlined.SaveAlt, Icons.Sharp.SaveAlt, Icons.TwoTone.SaveAlt)
val I.FastForward: ImageVector @Composable get() = styled(Icons.Rounded.FastForward, Icons.Filled.FastForward, Icons.Outlined.FastForward, Icons.Sharp.FastForward, Icons.TwoTone.FastForward)
val I.PushPin: ImageVector @Composable get() = styled(Icons.Rounded.PushPin, Icons.Filled.PushPin, Icons.Outlined.PushPin, Icons.Sharp.PushPin, Icons.TwoTone.PushPin)
val I.Sort: ImageVector @Composable get() = styled(Icons.Rounded.Sort, Icons.Filled.Sort, Icons.Outlined.Sort, Icons.Sharp.Sort, Icons.TwoTone.Sort)
val I.Image: ImageVector @Composable get() = styled(Icons.Rounded.Image, Icons.Filled.Image, Icons.Outlined.Image, Icons.Sharp.Image, Icons.TwoTone.Image)
val I.Mic: ImageVector @Composable get() = styled(Icons.Rounded.Mic, Icons.Filled.Mic, Icons.Outlined.Mic, Icons.Sharp.Mic, Icons.TwoTone.Mic)
val I.CloudUpload: ImageVector @Composable get() = styled(Icons.Rounded.CloudUpload, Icons.Filled.CloudUpload, Icons.Outlined.CloudUpload, Icons.Sharp.CloudUpload, Icons.TwoTone.CloudUpload)
val I.CloudDone: ImageVector @Composable get() = styled(Icons.Rounded.CloudDone, Icons.Filled.CloudDone, Icons.Outlined.CloudDone, Icons.Sharp.CloudDone, Icons.TwoTone.CloudDone)
val I.CloudDownload: ImageVector @Composable get() = styled(Icons.Rounded.CloudDownload, Icons.Filled.CloudDownload, Icons.Outlined.CloudDownload, Icons.Sharp.CloudDownload, Icons.TwoTone.CloudDownload)
val I.AccountCircle: ImageVector @Composable get() = styled(Icons.Rounded.AccountCircle, Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, Icons.Sharp.AccountCircle, Icons.TwoTone.AccountCircle)
val I.ContentCopy: ImageVector @Composable get() = styled(Icons.Rounded.ContentCopy, Icons.Filled.ContentCopy, Icons.Outlined.ContentCopy, Icons.Sharp.ContentCopy, Icons.TwoTone.ContentCopy)
