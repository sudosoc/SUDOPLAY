package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.data.AudioKind
import com.sudosoc.sudoplay.data.AudioKind.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryExtrasTest {
    @Test fun voiceNotesAndRecordingsAreNotMusic() {
        assertTrue(AudioKind.isVoice("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202648", "PTT-20261201-WA0001.opus"))
        assertTrue(AudioKind.isVoice("Recordings/Call", "Mum_261201.m4a"))
        assertTrue(AudioKind.isVoice("MIUI/sound_recorder", "a.mp3"))
        assertTrue(AudioKind.isVoice("Music", "x.amr"))
        assertEquals(Kind.Voice, AudioKind.of("Download", "PTT-1.opus", isMusic = false, isRecording = false, isTone = false))
        assertEquals(Kind.Voice, AudioKind.of("Whatever", "a.m4a", isMusic = true, isRecording = true, isTone = false))
    }

    @Test fun songsStayMusic() {
        assertFalse(AudioKind.isVoice("Music/Recording Studio Sessions", "song.mp3"))
        assertFalse(AudioKind.isVoice("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio", "AUD-20261201-WA0001.mp3"))
        assertEquals(Kind.Music, AudioKind.of("Music/SUDOPLAY", "song.m4a", isMusic = true, isRecording = false, isTone = false))
        assertEquals(Kind.Other, AudioKind.of("Ringtones", "tone.ogg", isMusic = false, isRecording = false, isTone = true))
        assertEquals(Kind.Other, AudioKind.of("Android/data/game", "click.ogg", isMusic = false, isRecording = false, isTone = false))
    }
}
