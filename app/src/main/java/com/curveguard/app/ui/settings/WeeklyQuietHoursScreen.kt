package com.curveguard.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.domain.QuietHoursEngine
import com.curveguard.app.ui.theme.CurveColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyQuietHoursScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()
    val weeklySlots by repo.weeklyQuietFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val days = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
    val slotMap = weeklySlots.associateBy { it.dayOfWeek to it.hour }

    Scaffold(
        containerColor = CurveColors.BgDark,
        topBar = {
            TopAppBar(
                title = { Text("Weekly Class & Quiet Schedule") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CurveColors.BgDark),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Set your recurring class/sleep hours. Any day can still be changed hour-by-hour from the Today screen.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { scope.launch { repo.applyWeeklyPreset("COLLEGE_9_TO_4") } },
                        label = { Text("College 9–4 + Sleep") }
                    )
                    AssistChip(
                        onClick = { scope.launch { repo.applyWeeklyPreset("NIGHT_OWL") } },
                        label = { Text("Night Owl (2–9a Sleep)") }
                    )
                    AssistChip(
                        onClick = { scope.launch { repo.applyWeeklyPreset("CLEAR_ALL") } },
                        label = { Text("All Hours Free") }
                    )
                }
            }

            days.forEach { (dayNum, dayName) ->
                item(key = "day_$dayNum") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(dayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            for (hr in 0..23) {
                                val isQuiet = slotMap[dayNum to hr]?.isQuiet ?: false
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isQuiet) CurveColors.ObsidianBlack else CurveColors.SurfaceCard)
                                        .border(
                                            1.dp,
                                            if (isQuiet) CurveColors.ObsidianSurface else CurveColors.GoldChampagne,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            scope.launch { repo.toggleWeeklySlotQuiet(dayNum, hr, !isQuiet) }
                                        }
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = QuietHoursEngine.formatHour(hr).replace(" ", ""),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isQuiet) CurveColors.IvoryOnDark else CurveColors.TextPrimary
                                        )
                                        Text(
                                            text = if (isQuiet) "Q" else "F",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isQuiet) CurveColors.GoldLight else CurveColors.GoldDeep
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
