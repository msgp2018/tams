package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.presets.SipPresets
import com.example.data.presets.SipProviderPreset

@Composable
fun GuideScreen(
    onUsePreset: (SipProviderPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner with generated artwork
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_guide_hero_1798016929688),
                    contentDescription = "راهنمای تماس اینترنتی خصوصی",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC0B0F14))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Text(
                        text = "راهنمای واقعی تماس بدون سیم‌کارت در ایران",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "صادقانه و فنی: چه چیزی رایگان است، چه چیزی نیاز به حساب SIP دارد و پرایوت نامبر دقیقاً چطور کار می‌کند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }

            // Honest reality card 1
            GuideInfoCard(
                icon = Icons.Rounded.Info,
                tint = MaterialTheme.colorScheme.tertiary,
                title = "۱. چرا برای زنگ زدن به موبایل/ثابت به سایت SIP نیاز است؟",
                body = "هیچ اپلیکیشن اندرویدی به‌تنهایی نمی‌تواند رایگان و مستقیم به دکل‌های مخابراتی ایران (همراه اول، ایرانسل، رایتل یا مخابرات) وصل شود. این برنامه یک کلاینت کامل SIP/VoIP است که صدای شما را با اینترنت (بدون سیم‌کارت) به سرور SIP می‌فرستد و سرور آن را به شبکه تلفن تبدیل می‌کند."
            )

            // Honest reality card 2: Private number limitation
            GuideInfoCard(
                icon = Icons.Rounded.WarningAmber,
                tint = MaterialTheme.colorScheme.secondary,
                title = "۲. آیا همیشه «Private Number / شماره خصوصی» نمایش داده می‌شود؟",
                body = "در این برنامه هدرهای استاندارد RFC 3323 (شامل Privacy: id، هویت Anonymous و پیشوند *31#) ارسال می‌شوند. اما در تماس‌های ورودی به ایران، بسیاری از اپراتورها به‌دلیل قوانین ضدجعل شماره، هدر ناشناس را بازنویسی کرده یا یک شماره درگاه نشان می‌دهند. بنابراین نمایش دقیق «شماره خصوصی» به سیاست سرویس‌دهنده SIP و اپراتور مقصد بستگی دارد و هیچ برنامه‌ای نمی‌تواند آن را ۱۰۰٪ روی همه سیم‌کارت‌ها تضمین کند."
            )

            // Step by step checklist
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "مراحل شروع کار در ۵ دقیقه",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    StepRow("۱", "از لیست زیر یک سرویس انتخاب کنید (برای تست رایگان، Linphone SIP بسازید).")
                    StepRow("۲", "در سایت سرویس‌دهنده ثبت‌نام کرده و نام کاربری و رمز SIP را بردارید.")
                    StepRow("۳", "دکمه «استفاده در برنامه» را بزنید تا آدرس سرور و پورت خودکار وارد شود.")
                    StepRow("۴", "در تب «حساب SIP»، روی «تست پینگ» بزنید؛ اگر پورت UDP بسته بود، TLS 5061 را امتحان کنید.")
                    StepRow("۵", "حالت «شماره خصوصی (CLIR)» را روشن کرده و تماس اینترنتی بگیرید.")
                }
            }

            // Provider comparison cards
            Text(
                text = "معرفی سرویس‌های رایگان و ارزان",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp)
            )

            SipPresets.providers.filter { it.key != "custom" }.forEach { preset ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                color = if (preset.isFreeVoipOnly) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = preset.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (preset.isFreeVoipOnly) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = preset.descriptionFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "هزینه: ${preset.costFa}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "وضعیت شماره خصوصی: ${preset.clirNoteFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onUsePreset(preset) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("guide_use_${preset.key}"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("استفاده در برنامه", style = MaterialTheme.typography.labelMedium)
                            }
                            if (preset.officialUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(preset.officialUrl))
                                        runCatching { context.startActivity(intent) }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("باز کردن سایت", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // Iran network tips
            GuideInfoCard(
                icon = Icons.Rounded.Lock,
                tint = MaterialTheme.colorScheme.primary,
                title = "نکته مهم شبکه در ایران",
                body = "روی برخی اپراتورهای اینترنت ایران، پورت استاندارد UDP 5060 محدود یا بی‌ثبات است. پیشنهاد می‌شود در تنظیمات حساب، پروتکل TLS روی پورت 5061 یا TCP را انتخاب کنید و در تب حساب SIP با دکمه «تست پینگ» وضعیت پاسخ سرور را بررسی کنید."
            )

            // Legal & ethical note
            GuideInfoCard(
                icon = Icons.Rounded.Shield,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                title = "تذکر قانونی و حفظ حریم خصوصی",
                body = "این ابزار برای حفظ حریم خصوصی قانونی و تماس اینترنتی بدون سیم‌کارت طراحی شده است. لطفاً از تماس با شماره ناشناس صرفاً مطابق قوانین و برای اهداف مجاز استفاده کنید. هیچ اطلاعات تماس یا رمز عبور شما به سرور ما ارسال نمی‌شود."
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun GuideInfoCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StepRow(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
