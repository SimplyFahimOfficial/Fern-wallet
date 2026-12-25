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
        description = stringResource(R.string.import_fern_export_description)
    )

    Spacer(Modifier.height(12.dp))

    VideoArticleRow(
        videoUrl = null,
        articleUrl = null
    )

    Spacer(Modifier.height(24.dp))

    UploadFileStep(
        stepNumber = 2,
        // A restore merges into the wallet; it does not replace it (docs/BACKUP_FORMAT.md, restore semantics).
        text = stringResource(R.string.import_upload_backup_step),
        btnTitle = stringResource(R.string.import_upload_backup_button),
        description = stringResource(R.string.import_restore_merges_note),
        onUploadClick = onUploadClick
    )
}
