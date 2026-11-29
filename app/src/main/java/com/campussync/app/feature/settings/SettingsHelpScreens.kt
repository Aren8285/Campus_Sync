package com.campussync.app.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.campussync.app.R
import com.campussync.app.core.ui.components.ScreenHeader

@Composable
fun HelpLegalScreen(
    onBack: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_help), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_help_faq),
                style = MaterialTheme.typography.titleMedium
            )

            FaqItem(
                question = stringResource(R.string.settings_faq_1_q),
                answer = stringResource(R.string.settings_faq_1_a)
            )
            FaqItem(
                question = stringResource(R.string.settings_faq_2_q),
                answer = stringResource(R.string.settings_faq_2_a)
            )
            FaqItem(
                question = stringResource(R.string.settings_faq_3_q),
                answer = stringResource(R.string.settings_faq_3_a)
            )
            FaqItem(
                question = stringResource(R.string.settings_faq_4_q),
                answer = stringResource(R.string.settings_faq_4_a)
            )

            ReportBugButton()

            SettingsDivider()

            SettingsRow(
                title = stringResource(R.string.settings_terms),
                subtitle = stringResource(R.string.settings_terms_summary),
                onClick = onOpenTerms
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_privacy_policy),
                subtitle = stringResource(R.string.settings_privacy_policy_summary),
                onClick = onOpenPrivacy
            )
        }
    }
}

@Composable
private fun FaqItem(question: String, answer: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = question, style = MaterialTheme.typography.titleSmall)
        Text(
            text = answer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReportBugButton() {
    val context = LocalContext.current
    val packageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName ?: "1.0"
    val versionCode = packageInfo?.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            it.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            it.versionCode.toLong()
        }
    } ?: 1L

    Button(
        onClick = {
            val body = context.getString(
                R.string.settings_bug_body,
                Build.MANUFACTURER,
                Build.MODEL,
                Build.VERSION.RELEASE,
                versionName,
                versionCode
            )
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:${context.getString(R.string.settings_bug_email)}")
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_bug_subject))
                putExtra(Intent.EXTRA_TEXT, body)
            }
            runCatching { context.startActivity(intent) }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = stringResource(R.string.settings_report_bug))
    }
}

@Composable
fun TermsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LegalScreen(
        title = stringResource(R.string.settings_terms),
        paragraphs = stringArrayResource(R.array.settings_terms_paragraphs).toList(),
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun PrivacyPolicyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LegalScreen(
        title = stringResource(R.string.settings_privacy_policy),
        paragraphs = stringArrayResource(R.array.settings_privacy_paragraphs).toList(),
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
private fun LegalScreen(
    title: String,
    paragraphs: List<String>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = title, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_legal_placeholder),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error
            )
            paragraphs.forEach { paragraph ->
                Text(text = paragraph, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
