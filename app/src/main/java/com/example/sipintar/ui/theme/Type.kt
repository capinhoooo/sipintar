package com.example.sipintar.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.sipintar.R

val BeVietnamPro = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_bold, FontWeight.Bold),
    Font(R.font.be_vietnam_pro_extrabold, FontWeight.ExtraBold),
)

// Display tracking mirrors Atlas Capture (-0.035em); body keeps Apple's slightly tight text tracking.
private val display = TextStyle(fontFamily = BeVietnamPro, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em)
private val body = TextStyle(fontFamily = BeVietnamPro, letterSpacing = (-0.01).em)

val SiTypography = Typography(
    displayLarge = display.copy(fontSize = 44.sp, lineHeight = 46.sp),
    displayMedium = display.copy(fontSize = 36.sp, lineHeight = 40.sp),
    displaySmall = display.copy(fontSize = 30.sp, lineHeight = 34.sp),
    headlineLarge = display.copy(fontSize = 28.sp, lineHeight = 32.sp),
    headlineMedium = display.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    headlineSmall = display.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = body.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleMedium = body.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = body.copy(fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = body.copy(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = body.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = body.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    labelMedium = body.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = body.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.02.em),
)
