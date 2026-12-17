package com.walkerpro.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.walkerpro.app.data.cachedPoints
import com.walkerpro.app.data.cachedSteps

class StepWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val steps = context.cachedSteps
        val points = context.cachedPoints
        provideContent {
            Column(
                GlanceModifier.background(ColorProvider(Color(0xFF0B0B0B), Color(0xFF0B0B0B))).padding(10.dp)
            ) {
                Text("Walker pro", style = TextStyle(color = ColorProvider(Color(0xFFFCDC04), Color(0xFFFCDC04)), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                Text("$steps steps today", style = TextStyle(color = ColorProvider(Color.White, Color.White), fontSize = 14.sp))
                Text("$points points", style = TextStyle(color = ColorProvider(Color(0xFFB9B9B9), Color(0xFFB9B9B9)), fontSize = 11.sp))
            }
        }
    }
}

class StepWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StepWidget()
}
