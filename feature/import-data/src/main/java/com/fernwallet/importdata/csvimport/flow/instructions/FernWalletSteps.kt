package com.fernwallet.importdata.csvimport.flow.instructions

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R

@Composable
fun FernWalletSteps(
    onUploadClick: () -> Unit
) {
    Spacer(Modifier.height(12.dp))

    StepTitle(
        number = 1,
        title = stringResource(R.string.export_data),
        description = """
            Settings > "Backup data" (do NOT use "Export to CSV"!)
            Backups made by Ivy Wallet are read too.
        """.trimIndent()
    )

    Spacer(Modifier.height(12.dp))

    VideoArticleRow(
        videoUrl = null,
        articleUrl = null
    )

    Spacer(Modifier.height(24.dp))

    UploadFileStep(
        stepNumber = 2,
        text = stringResource(R.string.import_upload_backup_step),
        btnTitle = stringResource(R.string.import_upload_backup_button),
        onUploadClick = onUploadClick
    )
}
