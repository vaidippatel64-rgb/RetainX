package com.curveguard.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.MainActivity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.domain.ForgettingCurveEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

private data class WidgetItem(
    val chapterId: Long,
    val title: String,
    val subjectName: String,
    val retentionPct: Int,
    val isImp: Boolean
)

class CurveGuardWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (isImpDay, items) = withContext(Dispatchers.IO) {
            val app = context.applicationContext as CurveGuardApp
            val db = app.container.database
            val now = System.currentTimeMillis()
            val today = LocalDate.now().toEpochDay()
            val subjects = db.subjectDao().getAll().associateBy { it.id }
            val chapters = db.chapterDao().getAll()
            val todayTasks = db.plannedTaskDao().getAll().filter { it.epochDay == today && !it.isCompleted }

            val dueChapters = chapters
                .filter { it.status != ChapterStatus.NOT_STARTED && ForgettingCurveEngine.isOverdue(it, now) }
                .sortedWith(
                    compareByDescending<com.curveguard.app.data.local.ChapterEntity> { it.isImpChapter }
                        .thenBy { ForgettingCurveEngine.currentRetention(it, now) }
                )

            val plannedChapters = todayTasks.mapNotNull { t ->
                chapters.firstOrNull { it.id == t.chapterId }
            }

            val combined = (dueChapters + plannedChapters)
                .distinctBy { it.id }
                .take(4)
                .map { ch ->
                    val pct = if (ch.status == ChapterStatus.NOT_STARTED) 100
                    else (ForgettingCurveEngine.currentRetention(ch, now) * 100).roundToInt()
                    WidgetItem(
                        chapterId = ch.id,
                        title = ch.title,
                        subjectName = subjects[ch.subjectId]?.name ?: "Study",
                        retentionPct = pct,
                        isImp = ch.isImpChapter
                    )
                }

            val impDay = combined.any { it.isImp } || todayTasks.any { it.isImpTask }
            impDay to combined
        }

        provideContent {
            val openAppIntent = Intent(context, MainActivity::class.java)
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(Color(0xFFF7F3EB)))
                    .padding(12.dp)
                    .clickable(actionStartActivity(openAppIntent))
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CurveGuard",
                        style = TextStyle(
                            color = ColorProvider(Color(0xFF121217)),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    if (isImpDay) {
                        Text(
                            text = "★ IMP DAY",
                            style = TextStyle(
                                color = ColorProvider(Color(0xFF9A7420)),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(8.dp))

                if (items.isEmpty()) {
                    Text(
                        text = "All chapters above target. Tap to plan or log in Vault.",
                        style = TextStyle(color = ColorProvider(Color(0xFF6B655D)), fontSize = 12.sp)
                    )
                } else {
                    for (item in items) {
                        val timerIntent = Intent(context, MainActivity::class.java).apply {
                            putExtra(MainActivity.EXTRA_NAV_CHAPTER_TIMER_ID, item.chapterId)
                        }
                        val barColor = when {
                            item.retentionPct < 80 -> Color(0xFFB91C1C)
                            item.isImp -> Color(0xFF9A7420)
                            else -> Color(0xFF157347)
                        }
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable(actionStartActivity(timerIntent)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (if (item.isImp) "★ " else "• ") + item.title,
                                maxLines = 1,
                                style = TextStyle(
                                    color = ColorProvider(Color(0xFF171614)),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Spacer(modifier = GlanceModifier.width(8.dp))
                            Text(
                                text = "${item.retentionPct}%",
                                style = TextStyle(
                                    color = ColorProvider(barColor),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            runCatching { CurveGuardWidget().updateAll(context) }
        }
    }
}

class CurveGuardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CurveGuardWidget()
}
