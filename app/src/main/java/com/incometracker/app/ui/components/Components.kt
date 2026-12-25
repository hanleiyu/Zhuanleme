package com.incometracker.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.R
import com.incometracker.app.ui.theme.AppColors

val CardShape = RoundedCornerShape(18.dp)
private val ButtonShape = RoundedCornerShape(10.dp)

/** Fixed-width digits, so ticking and stacked figures do not jump. */
val TabularFigures = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = AppColors.Card,
        border = BorderStroke(1.dp, AppColors.Border),
        shadowElevation = 1.dp,
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = AppColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
}

/** Same line box with or without the taller Chinese fallback glyphs, so `23 天` lines up with `¥12,000`. */
private val FixedLineStyle = TabularFigures.copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** Single-line text that shrinks until it fits its width, down to [minSize]. */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AppColors.TextPrimary,
    fontSize: TextUnit,
    minSize: TextUnit = 8.sp,
    fontWeight: FontWeight = FontWeight.Bold,
    textAlign: TextAlign? = null,
) {
    var size by remember(text.length, fontSize) { mutableStateOf(fontSize) }
    var settled by remember(text.length, fontSize) { mutableStateOf(false) }
    Text(
        text = text,
        modifier = modifier.drawWithContent { if (settled) drawContent() },
        color = color,
        fontSize = size,
        lineHeight = size * 1.3f,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        style = FixedLineStyle,
        onTextLayout = {
            if (it.didOverflowWidth && size > minSize) size *= 0.94f else settled = true
        },
    )
}

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).background(color, CircleShape))
}

@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = AppColors.AmberTint,
    border: Color = AppColors.AmberBorder,
    color: Color = AppColors.AmberText,
) {
    Text(
        text = text,
        modifier = modifier
            .background(background, CircleShape)
            .border(1.dp, border, CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** 实发 for a salary that has arrived, 预估 for one that has not. */
@Composable
fun SalaryStatusPill(isActual: Boolean, modifier: Modifier = Modifier) {
    if (isActual) {
        Pill("实发", modifier, AppColors.Mint, AppColors.MintStrong, AppColors.EmeraldDark)
    } else {
        Pill("预估", modifier, Color(0xFFE8EDF2), Color(0xFFB6C2CF), AppColors.TextPrimary)
    }
}

/** Marks a monthly amount that includes the housing fund. */
@Composable
fun HousingFundPill(modifier: Modifier = Modifier) =
    Pill("含公积金", modifier, AppColors.Mint, AppColors.MintStrong, AppColors.EmeraldDark)

@Composable
fun SmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    color: Color = AppColors.Emerald,
    background: Color = AppColors.Mint,
    border: Color = AppColors.MintStrong,
) {
    Row(
        modifier = modifier
            .clip(ButtonShape)
            .background(background)
            .border(1.dp, border, ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(16.dp), tint = color)
            Box(Modifier.width(4.dp))
        }
        Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun AddButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    SmallButton(text, onClick, modifier, icon = R.drawable.ic_add)

@Composable
fun IconSquareButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(ButtonShape)
            .background(AppColors.Card)
            .border(1.dp, AppColors.Border, ButtonShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, Modifier.size(20.dp), tint = AppColors.TextPrimary)
    }
}

/** One column of a [StatRow]. */
data class Stat(
    val label: String,
    val value: String,
    val valueColor: Color = AppColors.TextPrimary,
    val isEstimated: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatRow(
    stats: List<Stat>,
    modifier: Modifier = Modifier,
    background: Color = AppColors.Panel,
    border: Color = AppColors.Border,
    labelColor: Color = AppColors.TextSecondary,
    labelWeight: FontWeight = FontWeight.SemiBold,
    valueSize: TextUnit = 17.sp,
) {
    val shape = RoundedCornerShape(12.dp)
    val weights = stats.map { if (it.isEstimated) 1.15f else 1f }
    Row(
        modifier
            .fillMaxWidth()
            .background(background, shape)
            .border(1.dp, border, shape)
            .padding(vertical = 12.dp)
            .drawBehind {
                weights.runningReduce(Float::plus).dropLast(1).forEach { offset ->
                    val x = size.width * offset / weights.sum()
                    drawLine(border, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
            },
    ) {
        stats.forEachIndexed { index, stat ->
            Column(
                Modifier.weight(weights[index]).padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Wraps the pill under the label when a narrow screen or large text leaves no room.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FitText(stat.label, color = labelColor, fontSize = 13.sp, fontWeight = labelWeight)
                    if (stat.isEstimated) SalaryStatusPill(isActual = false)
                }
                FitText(stat.value, color = stat.valueColor, fontSize = valueSize, minSize = 11.sp)
            }
        }
    }
}
