package com.example.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AccentBackgroundContrastTest {

    @Test
    fun allSixAccentsMeetAllWcagContrastAndSeparationRequirements() {
        val report = StringBuilder()
        report.appendLine("| Accent | text-primary vs bgTop | text-primary vs glow+top | text-primary vs bgMid | text-primary vs bgBottom | text-primary vs card | text-secondary vs card | accent-text vs card | accent-text vs bgTop | on-accent vs accent |")
        report.appendLine("|--------|----------------------|--------------------------|----------------------|-------------------------|---------------------|------------------------|---------------------|----------------------|---------------------|")

        for (preset in AccentPreset.entries) {
            val tokens = tokensFor(ShadeThemePreset.CALM, preset)
            val bg = tokens.accentBackground
            val glowOverTop = AccentBackgroundEngine.compositeOver(bg.bgGlow, bg.bgTop)
            val cardOverBottom = AccentBackgroundEngine.compositeOver(bg.cardSurface, bg.bgBottom)

            val pVsTop = AccentBackgroundEngine.contrastRatio(tokens.fgPrimary, bg.bgTop)
            val pVsGlowTop = AccentBackgroundEngine.contrastRatio(tokens.fgPrimary, glowOverTop)
            val pVsMid = AccentBackgroundEngine.contrastRatio(tokens.fgPrimary, bg.bgMid)
            val pVsBottom = AccentBackgroundEngine.contrastRatio(tokens.fgPrimary, bg.bgBottom)
            val pVsCard = AccentBackgroundEngine.contrastRatio(tokens.fgPrimary, cardOverBottom)
            val sVsCard = AccentBackgroundEngine.contrastRatio(tokens.fgSecondary, cardOverBottom)
            val aVsCard = AccentBackgroundEngine.contrastRatio(tokens.accentText, cardOverBottom)
            val aVsTop = AccentBackgroundEngine.contrastRatio(tokens.accentText, bg.bgTop)
            val onVsAccent = AccentBackgroundEngine.contrastRatio(tokens.onAccent, tokens.accent)

            report.appendLine(
                String.format(
                    Locale.US,
                    "| %s | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 | %.2f:1 |",
                    preset.label, pVsTop, pVsGlowTop, pVsMid, pVsBottom, pVsCard, sVsCard, aVsCard, aVsTop, onVsAccent
                )
            )

            assertTrue("${preset.label}: fgPrimary vs bgTop ($pVsTop) must be >= 7.0", pVsTop >= 7.0)
            assertTrue("${preset.label}: fgPrimary vs glow+top ($pVsGlowTop) must be >= 7.0", pVsGlowTop >= 7.0)
            assertTrue("${preset.label}: fgPrimary vs bgMid ($pVsMid) must be >= 7.0", pVsMid >= 7.0)
            assertTrue("${preset.label}: fgPrimary vs bgBottom ($pVsBottom) must be >= 7.0", pVsBottom >= 7.0)
            assertTrue("${preset.label}: fgPrimary vs card ($pVsCard) must be >= 7.0", pVsCard >= 7.0)
            assertTrue("${preset.label}: fgSecondary vs card ($sVsCard) must be >= 4.5", sVsCard >= 4.5)
            assertTrue("${preset.label}: accentText vs card ($aVsCard) must be >= 4.5", aVsCard >= 4.5)
            assertTrue("${preset.label}: accentText vs bgTop ($aVsTop) must be >= 4.5", aVsTop >= 4.5)
            assertTrue("${preset.label}: onAccent vs accent ($onVsAccent) must be >= 4.5", onVsAccent >= 4.5)
        }

        println(report.toString())
    }
}
