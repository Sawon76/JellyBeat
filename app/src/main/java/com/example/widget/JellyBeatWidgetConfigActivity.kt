package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.example.ui.theme.SquircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.theme.ShadeTubeTheme

/**
 * Optional configuration activity for JellyBeat home screen widgets:
 * lets the user choose Art Background vs Solid Tonal style and toggle the Heart (Like) button.
 */
class JellyBeatWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val initialArtBg = WidgetStylePrefs.useArtBackground(this, appWidgetId)
        val initialShowHeart = WidgetStylePrefs.showHeartButton(this, appWidgetId)

        setContent {
            ShadeTubeTheme {
                var useArtBackground by remember { mutableStateOf(initialArtBg) }
                var showHeart by remember { mutableStateOf(initialShowHeart) }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Customize JellyBeat Widget",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Match your notification player with album artwork or use a clean tonal card.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = SquircleShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Album art background", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Off uses a solid Material You tonal gradient",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    LiquidGlassToggle(
                                        checked = useArtBackground,
                                        onCheckedChange = { useArtBackground = it }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Show favorite (heart) button", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "One-tap like toggle on Standard & Large widgets",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    LiquidGlassToggle(
                                        checked = showHeart,
                                        onCheckedChange = { showHeart = it }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Button(
                            onClick = {
                                WidgetStylePrefs.save(this@JellyBeatWidgetConfigActivity, appWidgetId, useArtBackground, showHeart)
                                JellyBeatWidgetUpdater.refreshFromCurrentOrSavedState(this@JellyBeatWidgetConfigActivity)
                                val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                setResult(RESULT_OK, result)
                                finish()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = SquircleShape(16.dp)
                        ) {
                            Text("Save Widget", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
