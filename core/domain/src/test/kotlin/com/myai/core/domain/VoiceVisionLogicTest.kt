package com.myai.core.domain

import com.myai.core.inference.EngineCapabilities
import com.myai.core.model.AppSettings
import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.Lang
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import com.myai.core.model.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    @Test fun codeBlocksAreNotReadAloud() {
        val md = "Here is code:\n```kotlin\nval x = 1\n```\nDone."
        val plain = SpeechText.toPlain(md)
        assertFalse(plain.contains("val x"))
        assertTrue(plain.contains("Here is code"))
        assertTrue(plain.contains("Done."))
    }

    @Test fun unclosedCodeFenceIsDropped() {
        assertEquals("Intro", SpeechText.toPlain("Intro\n```\nstill code"))
    }

    @Test fun markdownMarkersAreStripped() {
        val plain = SpeechText.toPlain("## Title\n**bold** and *it* and `code` and [link](https://x.y/z)\n- item one\n> quote")
        assertEquals("Title\nbold and it and code and link\nitem one\nquote", plain)
    }

    @Test fun snakeCaseWordsKeepTheirUnderscores() {
        assertEquals("use my_var here", SpeechText.toPlain("use my_var here"))
    }

    @Test fun urlsAreRemoved() {
        assertEquals("See", SpeechText.toPlain("See https://example.com/page?q=1").trim())
    }

    @Test fun urduSentencesAreSplitAtUrduFullStop() {
        val parts = SpeechText.chunks("یہ پہلا جملہ ہے۔ یہ دوسرا ہے۔", 20)
        assertEquals(2, parts.size)
    }

    @Test fun chunksRespectMaxLengthAndNeverReturnBlank() {
        val text = ("word ".repeat(200) + ". ") + "x".repeat(700)
        val parts = SpeechText.chunks(text, 100)
        assertTrue(parts.isNotEmpty())
        assertTrue(parts.all { it.isNotBlank() && it.length <= 100 })
    }

    @Test fun shortSentencesAreMergedIntoOnePiece() {
        assertEquals(listOf("One. Two. Three."), SpeechText.chunks("One. Two. Three.", 100))
    }

    @Test fun onlyCodeGivesNothingToSpeak() {
        assertTrue(SpeechText.prepare("```\nonly code\n```").isEmpty())
    }
}

class SpeechErrorsTest {
    @Test fun noSpeechIsNotAFault() {
        assertTrue(SpeechErrors.isNoSpeech(6))
        assertTrue(SpeechErrors.isNoSpeech(7))
        assertFalse(SpeechErrors.isNoSpeech(3))
    }

    @Test fun permissionErrorIsRecognised() {
        assertTrue(SpeechErrors.isPermission(9))
        assertTrue(SpeechErrors.describe(9).contains("permission", ignoreCase = true))
    }

    @Test fun everyCodeHasANonBlankMessage() {
        (-5..20).forEach { assertTrue("code $it", SpeechErrors.describe(it).isNotBlank()) }
    }

    @Test fun onDeviceUnavailableExplainsThePrivacyTradeoff() {
        val m = SpeechErrors.describe(SpeechErrors.ON_DEVICE_UNAVAILABLE)
        assertTrue(m.contains("On-device recognition only"))
        assertTrue(m.contains("leave the phone"))
    }
}

class ImageSupportTest {
    private fun model(source: ModelSource, images: Boolean) =
        ModelInfo("m", "Gemma", source, 4096, images, null, null, null)

    @Test fun noModelIsExplained() {
        assertTrue(imageSupportOf(null) is ImageSupport.Unavailable)
    }

    @Test fun remoteModelsNeverGetImages() {
        val r = imageSupportOf(model(ModelSource.REMOTE, true)) as ImageSupport.Unavailable
        assertTrue(r.reason.contains("Online"))
    }

    @Test fun textOnlyLocalModelExplainsMmproj() {
        val r = imageSupportOf(model(ModelSource.LOCAL_GGUF, false)) as ImageSupport.Unavailable
        assertTrue(r.reason.contains("mmproj"))
        assertTrue(r.reason.contains("Gemma"))
    }

    @Test fun visionLocalModelIsReady() {
        assertEquals(ImageSupport.Ready, imageSupportOf(model(ModelSource.LOCAL_GGUF, true)))
    }
}

class PromptBuilderImagesTest {
    private val builder = PromptBuilder()
    private val conv = Conversation("c", "t", null, null, false, 0, 0)
    private val vision = EngineCapabilities(supportsImages = true, supportsStreaming = true, maxContext = 4096)
    private val textOnly = EngineCapabilities(supportsImages = false, supportsStreaming = true, maxContext = 4096)

    private fun img(id: String) = Attachment(id, "/p/$id.jpg", "image/jpeg", 10, 10)
    private fun msg(i: Int, role: Role, text: String, vararg a: Attachment) =
        Message("m$i", "c", role, text, MessageStatus.COMPLETE, null, Lang.EN, a.toList(), i.toLong(), null)

    @Test fun newestImageMessageKeepsItsPictures() {
        val out = builder.build(conv, listOf(msg(1, Role.USER, "what is this?", img("a"))), emptyList(), AppSettings(), vision)
        assertEquals(listOf("/p/a.jpg"), out.last().imagePaths)
    }

    @Test fun olderPicturesAreNotResent() {
        val h = listOf(
            msg(1, Role.USER, "first", img("a")),
            msg(2, Role.ASSISTANT, "a cat"),
            msg(3, Role.USER, "second", img("b")),
            msg(4, Role.ASSISTANT, "a dog"),
            msg(5, Role.USER, "and its colour?"),
        )
        val turns = builder.build(conv, h, emptyList(), AppSettings(), vision).filter { it.role == Role.USER }
        assertEquals(emptyList<String>(), turns[0].imagePaths)
        assertEquals(listOf("/p/b.jpg"), turns[1].imagePaths)
        assertEquals(emptyList<String>(), turns[2].imagePaths)
    }

    @Test fun textOnlyEngineGetsNoPictures() {
        val out = builder.build(conv, listOf(msg(1, Role.USER, "hi", img("a"))), emptyList(), AppSettings(), textOnly)
        assertTrue(out.all { it.imagePaths.isEmpty() })
    }

    @Test fun morePicturesThanTheLimitAreCut() {
        val pics = (1..6).map { img("p$it") }.toTypedArray()
        val out = builder.build(conv, listOf(msg(1, Role.USER, "all", *pics)), emptyList(), AppSettings(), vision)
        assertEquals(PromptBuilder.MAX_IMAGES_PER_MESSAGE, out.last().imagePaths.size)
    }

    @Test fun pictureReservesContextSoLessHistoryFits() {
        val long = "x ".repeat(300)
        fun hist(withPic: Boolean) = (1..8).map { msg(it, if (it % 2 == 1) Role.USER else Role.ASSISTANT, long) } +
            (if (withPic) msg(9, Role.USER, long, img("a")) else msg(9, Role.USER, long))
        val s = AppSettings(contextWindow = 2048, maxNewTokens = 256)
        val without = builder.build(conv, hist(false), emptyList(), s, vision).size
        val with = builder.build(conv, hist(true), emptyList(), s, vision).size
        assertTrue("with=$with without=$without", with <= without)
    }
}
