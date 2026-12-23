// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whimsafe.app.R
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens

/**
 * Full-screen calm Welcome landing page presented on first launch before the 4-Step Setup Wizard.
 *
 * Human Paint-Over Boundary:
 * The hero illustration is loaded from `res/drawable-nodpi/whimsafe_welcome_hero.png` and
 * cataloged in `ART_ASSET_MANIFEST.md` so human artists can drop in updated artwork with zero
 * Kotlin changes.
 */
@Composable
fun WelcomeSplashScreen(
    onGetStarted: () -> Unit
) {
    val regionalProfile = remember { RegionalComplianceEngine.detectProfile() }
    val heroGradient = remember {
        Brush.verticalGradient(
            colors = listOf(
                WhimSafeVisualTokens.DeepBlueHero,
                Color(0xFF0F294E),
                Color(0xFF09162B)
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(heroGradient)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Bespoke WhimSafe Welcome Hero Artwork (drop-in paint-over drawable boundary)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, WhimSafeVisualTokens.SilverBorder.copy(alpha = 0.30f)),
                colors = CardDefaults.cardColors(containerColor = WhimSafeVisualTokens.DeepBlueHero)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.whimsafe_welcome_hero),
                    contentDescription = "WhimSafe Encrypted Vault Emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "WhimSafe",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "Know what you can spend guilt-free—while keeping bills, reserves, and savings untouchable.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = WhimSafeVisualTokens.SilverBorder,
                    textAlign = TextAlign.Center
                )
            }

            // Three calm, scannable trust highlights
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WelcomeHighlightCard(
                    icon = WhimSafeIcons.VaultChecksum,
                    title = "100% On-Device Encrypted Vault",
                    subtitle = "AES-256 SQLCipher + hardware Keystore • Zero cloud tracking or internet permission"
                )
                WelcomeHighlightCard(
                    icon = WhimSafeIcons.VerdictSafe,
                    title = "Instant Safe-to-Spend Clarity",
                    subtitle = "Automatic bill shielding, 24-hour cool-off guard, and offline Local AI coaching"
                )
                WelcomeHighlightCard(
                    icon = WhimSafeIcons.RegionalShield,
                    title = "Configured for ${regionalProfile.regionDisplayName}",
                    subtitle = "${regionalProfile.complianceFramework} • ${regionalProfile.dateOrder.patternLabel}"
                )
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))

            Button(
                onClick = onGetStarted,
                colors = ButtonDefaults.buttonColors(
                    containerColor = WhimSafeVisualTokens.CyanAccent,
                    contentColor = WhimSafeVisualTokens.DeepBlueHero
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
            ) {
                Text(
                    text = "Get Started",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Setup takes ~2 minutes • Everything stays encrypted on your device",
                style = MaterialTheme.typography.labelSmall,
                color = WhimSafeVisualTokens.SilverBorder.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WelcomeHighlightCard(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, WhimSafeVisualTokens.SilverBorder.copy(alpha = 0.16f)),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.07f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = WhimSafeVisualTokens.CyanAccent,
                modifier = Modifier.size(24.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = WhimSafeVisualTokens.SilverBorder.copy(alpha = 0.88f)
                )
            }
        }
    }
}
