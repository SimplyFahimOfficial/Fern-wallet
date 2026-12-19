package com.fernwallet.design.l1_buildingBlocks

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.fernwallet.design.l1_buildingBlocks.data.FernPadding
import com.fernwallet.design.utils.fernPadding
import com.fernwallet.design.utils.thenIf

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernText(
    modifier: Modifier = Modifier,
    text: String,
    typo: TextStyle,
    padding: FernPadding? = null
) {
    Text(
        modifier = Modifier
            .thenIf(padding != null) {
                fernPadding(fernPadding = padding!!)
            }
            .then(modifier),
        text = text,
        style = typo,
    )
}
