package com.padhai.focusgate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeClassifierTest {

    @Test
    fun studyVideosAreAllowed() {
        assertTrue(YouTubeClassifier.isStudyAllowed("Class 10 Maths Chapter 8 Trigonometry One Shot Bihar Board"))
        assertTrue(YouTubeClassifier.isStudyAllowed("द्विघात समीकरण कक्षा 10 गणित"))
        assertTrue(YouTubeClassifier.isStudyAllowed("Physics Wallah Class 10 Science Electricity"))
        assertTrue(YouTubeClassifier.isStudyAllowed("Hindi Grammar Samas Class 10"))
        assertTrue(YouTubeClassifier.isStudyAllowed("बिहार बोर्ड मैट्रिक सामाजिक विज्ञान इतिहास"))
        assertTrue(YouTubeClassifier.isStudyAllowed("Funny Maths Tricks Class 10"))
        assertTrue(YouTubeClassifier.isStudyAllowed("Chapter 5 Notes"))
        // Fixed false positive: genuine lecture series with "Episode"
        assertTrue(YouTubeClassifier.isStudyAllowed("NCERT History Lecture Episode 2"))
        assertTrue(YouTubeClassifier.isStudyAllowed("Class 10 History Movie Explanation NCERT"))
    }

    @Test
    fun entertainmentLongVideosAreBlocked() {
        assertFalse(YouTubeClassifier.isStudyAllowed("How to Create Motion Ads Using Muse AI and Claude"))
        assertFalse(YouTubeClassifier.isStudyAllowed("FREE Skydive Alternative! Control Your Computer"))
        assertFalse(YouTubeClassifier.isStudyAllowed("4 New AI Agents: Dots vs Muse vs Grok Bot. One Is Free"))
        assertFalse(YouTubeClassifier.isStudyAllowed("The story of Power !"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Bhojpuri Song 2026 Official Video"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Class 10 Song"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Comedy Video Funny Moments"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Motivational Lecture"))
        // Fixed bypasses: distraction keywords paired with study terms
        assertFalse(YouTubeClassifier.isStudyAllowed("Class 10 Board Exam Comedy"))
        assertFalse(YouTubeClassifier.isStudyAllowed("JEE NEET Meme Compilation"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Class 12 Dance Performance"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Class 10 Crypto Trading Tips"))
        assertFalse(YouTubeClassifier.isStudyAllowed("कक्षा 10 कॉमेडी मस्ती"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Full Movie Hindi Dubbed"))
        assertFalse(YouTubeClassifier.isStudyAllowed("New Show Episode 14"))
    }

    @Test
    fun genericTechWordsAloneDoNotCountAsStudy() {
        assertFalse(YouTubeClassifier.isStudyAllowed("Python Tutorial for Beginners Full Course"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Coding Tutorial Course"))
        assertFalse(YouTubeClassifier.isStudyAllowed("Best Smartphone Review and Unboxing"))
    }
}
