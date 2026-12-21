package com.gaadiadda.college.gatekeeper.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gaadiadda.college.gatekeeper.R
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaColors
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaSpacing

enum class PillTone {
    NAVY_SOLID,
    ORANGE_ACCENT,
    OUTLINED_LIGHT,
}

@Composable
fun brandTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GaadiAddaColors.Orange,
    unfocusedBorderColor = GaadiAddaColors.Navy,
    focusedTextColor = GaadiAddaColors.Navy,
    unfocusedTextColor = GaadiAddaColors.Navy,
    focusedLabelColor = GaadiAddaColors.Navy,
    unfocusedLabelColor = GaadiAddaColors.Navy,
    focusedContainerColor = GaadiAddaColors.White,
    unfocusedContainerColor = GaadiAddaColors.White,
    disabledContainerColor = GaadiAddaColors.LightGrey,
    disabledBorderColor = GaadiAddaColors.Navy,
    disabledTextColor = GaadiAddaColors.Navy,
    disabledLabelColor = GaadiAddaColors.Navy,
    cursorColor = GaadiAddaColors.Navy,
)

/**
 * Uncropped, untinted original brand logo placed strictly on White with
 * separate "College Edition" text label (per DESIGN.md).
 */
@Composable
fun BrandHeader(
    subtitle: String = "College Edition",
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = GaadiAddaColors.White,
            shape = RoundedCornerShape(6.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_logo),
                contentDescription = "GaadiAdda",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(34.dp)
                    .widthIn(max = 128.dp),
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(GaadiAddaColors.Navy),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            color = GaadiAddaColors.Navy,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BrandCard(
    highlighted: Boolean = false,
    secondarySurface: Boolean = false,
    padding: Dp = GaadiAddaSpacing.Lg,
    spacing: Dp = GaadiAddaSpacing.Sm,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (secondarySurface) GaadiAddaColors.LightGrey else GaadiAddaColors.White,
        ),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
        ),
    ) {
        Column(
            modifier = Modifier.padding(padding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    tone: PillTone = PillTone.OUTLINED_LIGHT,
    @DrawableRes iconRes: Int? = null,
    modifier: Modifier = Modifier,
) {
    val bg: Color
    val fg: Color
    val border: BorderStroke?
    when (tone) {
        PillTone.NAVY_SOLID -> {
            bg = GaadiAddaColors.Navy
            fg = GaadiAddaColors.White
            border = null
        }
        PillTone.ORANGE_ACCENT -> {
            bg = GaadiAddaColors.Orange
            fg = GaadiAddaColors.Navy
            border = BorderStroke(1.dp, GaadiAddaColors.Navy)
        }
        PillTone.OUTLINED_LIGHT -> {
            bg = GaadiAddaColors.LightGrey
            fg = GaadiAddaColors.Navy
            border = BorderStroke(1.dp, GaadiAddaColors.Navy)
        }
    }
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * High-contrast outdoor-readable license plate display badge.
 * Always White surface with bold 2dp Navy outline and wide-tracked monospace characters.
 */
@Composable
fun PlateDisplayBadge(
    plate: String,
    large: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.semantics {
            contentDescription = "Vehicle plate $plate"
        },
        color = GaadiAddaColors.White,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(2.dp, GaadiAddaColors.Navy),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(if (large) 48.dp else 34.dp)
                    .background(GaadiAddaColors.Navy),
            )
            Text(
                text = plate,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (large) 24.sp else 17.sp,
                letterSpacing = if (large) 2.sp else 1.2.sp,
                color = GaadiAddaColors.Navy,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = if (large) 18.dp else 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun IconCircleBadge(
    @DrawableRes iconRes: Int,
    containerColor: Color = GaadiAddaColors.LightGrey,
    iconTint: Color = GaadiAddaColors.Navy,
    borderColor: Color = GaadiAddaColors.Navy,
    size: Dp = 56.dp,
    iconSize: Dp = 28.dp,
    contentDescription: String? = null,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.5.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes iconRes: Int? = null,
    height: Dp = 52.dp,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        colors = ButtonDefaults.buttonColors(
            containerColor = GaadiAddaColors.Navy,
            contentColor = GaadiAddaColors.White,
            disabledContainerColor = GaadiAddaColors.LightGrey,
            disabledContentColor = GaadiAddaColors.Navy,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = GaadiAddaColors.Navy,
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AccentActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes iconRes: Int? = null,
    height: Dp = 54.dp,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, GaadiAddaColors.Navy),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        colors = ButtonDefaults.buttonColors(
            containerColor = GaadiAddaColors.Orange,
            contentColor = GaadiAddaColors.Navy,
            disabledContainerColor = GaadiAddaColors.LightGrey,
            disabledContentColor = GaadiAddaColors.Navy,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = GaadiAddaColors.Navy,
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SecondaryOutlinedButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    @DrawableRes iconRes: Int? = null,
    height: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, GaadiAddaColors.Navy),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = GaadiAddaColors.White,
            contentColor = GaadiAddaColors.Navy,
            disabledContainerColor = GaadiAddaColors.LightGrey,
            disabledContentColor = GaadiAddaColors.Navy,
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = GaadiAddaColors.Navy,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = GaadiAddaColors.Navy,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val clickableMod = if (onClick != null) {
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
    } else {
        modifier
    }
    Surface(
        modifier = clickableMod,
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, GaadiAddaColors.Navy),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = GaadiAddaColors.Navy,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = GaadiAddaColors.Navy,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DetailRow(
    label: String,
    value: String,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = if (maxLines > 1) Alignment.Top else Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = GaadiAddaColors.Navy,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        )
    }
}

@Composable
fun BannerCard(
    title: String,
    body: String? = null,
    @DrawableRes iconRes: Int,
    highlighted: Boolean = true,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BrandCard(
        highlighted = highlighted,
        secondarySurface = true,
        padding = GaadiAddaSpacing.Md,
        spacing = GaadiAddaSpacing.Sm,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = GaadiAddaColors.Navy,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = GaadiAddaColors.Navy,
                )
                if (!body.isNullOrBlank()) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = GaadiAddaColors.Navy,
                    )
                }
            }
        }
        if (content != null) {
            content()
        }
    }
}

@Composable
fun StepProgressRow(
    steps: List<String>,
    activeIndex: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { idx, label ->
            val isActive = idx == activeIndex
            val isDone = idx < activeIndex
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp),
                color = when {
                    isActive -> GaadiAddaColors.Orange
                    isDone -> GaadiAddaColors.Navy
                    else -> GaadiAddaColors.LightGrey
                },
                border = BorderStroke(1.dp, GaadiAddaColors.Navy),
            ) {
                Text(
                    text = "${idx + 1}. $label",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDone) GaadiAddaColors.White else GaadiAddaColors.Navy,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}
