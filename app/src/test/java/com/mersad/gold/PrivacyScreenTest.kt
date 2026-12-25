
package com.mersad.gold

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.domain.PrivacyText
import com.mersad.gold.ui.PrivacyActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyScreenTest {

    private fun buildActivity(): PrivacyActivity {
        return Robolectric.buildActivity(PrivacyActivity::class.java)
            .setup()
            .get()
    }

    private fun collectTexts(view: View): List<String> {
        val result = mutableListOf<String>()

        if (view is TextView) {
            result.add(view.text?.toString().orEmpty())
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                result.addAll(collectTexts(view.getChildAt(index)))
            }
        }

        return result
    }

    private fun findTextView(view: View, expected: String): TextView? {
        if (view is TextView && view.text?.toString() == expected) {
            return view
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                val found = findTextView(view.getChildAt(index), expected)
                if (found != null) return found
            }
        }

        return null
    }

    @Test
    fun allPrivacySectionTitlesAreVisibleOnRealScreen() {
        val activity = buildActivity()

        val visibleTexts = collectTexts(activity.window.decorView)

        PrivacyText.sections().forEach { section ->
            assertTrue(
                "Privacy section is missing from screen: ${section.title}",
                visibleTexts.contains(section.title)
            )
        }
    }

    @Test
    fun publishedPolicyButtonOpensCorrectGitHubPagesUrl() {
        val activity = buildActivity()

        val button = findTextView(
            activity.window.decorView,
            "افتح النسخة المنشورة من السياسة"
        )

        assertNotNull("Published policy button was not found", button)

        button!!.performClick()

        val startedIntent = shadowOf(activity).nextStartedActivity

        assertNotNull("No browser intent was started", startedIntent)

        assertEquals(
            "Published policy intent must use ACTION_VIEW",
            Intent.ACTION_VIEW,
            startedIntent.action
        )

        val actualUrl = startedIntent.data?.toString().orEmpty()

        assertEquals(
            "Published policy URL must be GitHub Pages, not Google Drive",
            PrivacyActivity.PUBLIC_URL,
            actualUrl
        )

        assertFalse(
            "Google Drive must not be used as the published policy URL",
            actualUrl.contains("drive.google.com", ignoreCase = true)
        )
    }

    @Test
    fun deletionInstructionsMustReferToMoreScreen() {
        val deletionText = PrivacyText.sections()
            .first { it.title.contains("حذف بياناتك") }
            .paragraphs
            .joinToString(" ")

        assertTrue(
            "Deletion instructions must mention the More screen",
            deletionText.contains("شاشة «المزيد»")
        )

        assertFalse(
            "Deletion instructions must not say the deletion is from the home screen",
            deletionText.contains("الشاشة الرئيسية")
        )
    }

    @Test
    fun privacyPolicyMustNotContainArabicIndicDigits() {
        val allPolicyText = buildString {
            append(PrivacyText.LAST_UPDATED)
            PrivacyText.sections().forEach { section ->
                append(section.title)
                section.paragraphs.forEach { append(it) }
            }
        }

        val arabicIndicDigits = Regex("[٠١٢٣٤٥٦٧٨٩]")

        assertFalse(
            "Privacy policy must use Western digits only",
            arabicIndicDigits.containsMatchIn(allPolicyText)
        )
    }

    @Test
    fun publishedUrlMustNotBeGoogleDrive() {
        assertFalse(
            "Google Drive URL is forbidden for the published policy",
            PrivacyActivity.PUBLIC_URL.contains("drive.google.com")
        )
    }

    @Test
    fun policyMustHaveNonEmptyLegalSections() {
        val sections = PrivacyText.sections()

        assertTrue("Privacy policy must contain sections", sections.isNotEmpty())

        sections.forEach { section ->
            assertTrue(
                "Section title must not be empty",
                section.title.isNotBlank()
            )

            assertTrue(
                "Section must contain at least one paragraph: ${section.title
}",
                section.paragraphs.isNotEmpty()
            )

            section.paragraphs.forEach {
                assertTrue(
                    "Privacy paragraph must not be empty",
                    it.isNotBlank()
                )
            }
        }
    }
}

