package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.PlusJakartaSansFontFamily

/**
 * Exact 5.14 Kuker brand logo matching kuker_splash.html, login.html, dashboard_layout.html,
 * and offline.html: architectural geometric K (#0F172A + #7C3AED) paired with Plus Jakarta Sans
 * ExtraBold "Kuker" wordmark in #0F172A.
 */
@Composable
fun KukerBrandLogo(
    iconSize: Dp = 42.dp,
    fontSizeSp: Float = 32f,
    spacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_kuker_brand_mark),
                contentDescription = stringResource(R.string.cd_pwa_logo),
                modifier = Modifier.size(iconSize),
            )
            Text(
                text = "Kuker",
                style = TextStyle(
                    color = Color(0xFF0F172A),
                    fontFamily = PlusJakartaSansFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = fontSizeSp.sp,
                    letterSpacing = (-0.04).em,
                    lineHeight = fontSizeSp.sp,
                ),
            )
        }
    }
}
