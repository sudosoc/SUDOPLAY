package com.sudosoc.sudoplay.data

/** Tells music apart from voice notes, call recordings and the like, which get their own section. */
object AudioKind {
    enum class Kind { Music, Voice, Other }

    private val voiceFolders = setOf(
        "whatsapp voice notes", "whatsapp business voice notes", "voice notes", "voicenotes", "voice memos", "voice", "ptt",
        "recordings", "recording", "recorder", "voice recorder", "voicerecorder", "sound recorder", "soundrecorder", "sound_recorder", "sound recordings",
        "call recordings", "call recording", "callrecordings", "callrecording", "call recorder", "callrecorder", "call_rec", "callrec", "call records", "phonerecord",
        "telegram voice", "تسجيلات", "التسجيلات",
    )

    fun isVoice(folder: String, fileName: String): Boolean {
        val name = fileName.lowercase()
        if (name.startsWith("ptt-") || name.startsWith("call recording") || name.endsWith(".amr") || name.endsWith(".awb")) return true
        return folder.lowercase().split('/').any { it.trim() in voiceFolders }
    }

    /** [isMusic], [isRecording] and [isTone] are Android's own marks on the file. */
    fun of(folder: String, fileName: String, isMusic: Boolean, isRecording: Boolean, isTone: Boolean): Kind = when {
        isTone && !isMusic -> Kind.Other
        isRecording || isVoice(folder, fileName) -> Kind.Voice
        isMusic -> Kind.Music
        else -> Kind.Other
    }
}
