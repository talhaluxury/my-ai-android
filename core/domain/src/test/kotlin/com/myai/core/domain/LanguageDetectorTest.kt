package com.myai.core.domain

import com.myai.core.model.Lang
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageDetectorTest {
    @Test fun detectsEnglish() = assertEquals(Lang.EN, LanguageDetector.detect("How do I bake bread at home?"))

    @Test fun detectsUrdu() = assertEquals(Lang.UR, LanguageDetector.detect("آپ کیسے ہیں؟ مجھے مدد چاہیے"))

    @Test fun detectsRomanUrdu() =
        assertEquals(Lang.ROMAN_UR, LanguageDetector.detect("mujhe batao ke aap kaise hain aur kya kar rahe ho"))

    @Test fun emptyIsUnknown() = assertEquals(Lang.UNKNOWN, LanguageDetector.detect("12345 !!!"))
}
