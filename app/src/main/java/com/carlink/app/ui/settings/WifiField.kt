package com.carlink.app.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.ui.theme.CarLinkTokens

/** The Wi-Fi name and password fields of the Settings Wi-Fi sheets, shared with the setup's networks step. */
@Composable
internal fun WifiField(value: String, onChange: (String) -> Unit, label: String, @DrawableRes icon: Int, error: String?,
                      password: Boolean = false, reveal: Boolean = false, onReveal: () -> Unit = {},
                      keyboardType: KeyboardType = KeyboardType.Text) {
    val scheme = MaterialTheme.colorScheme
    val colors = CarLinkTokens.colors
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyLarge,
        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(CarLinkTokens.dimens.iconTertiary + 4.dp)) },
        trailingIcon = if (password) ({
            Text(stringResource(if (reveal) R.string.carlink_settings_wifi_hide else R.string.carlink_settings_wifi_show),
                style = MaterialTheme.typography.labelMedium, color = scheme.primary,
                modifier = Modifier.padding(end = 12.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onReveal).padding(12.dp))
        }) else null,
        visualTransformation = if (password && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.glassFill, unfocusedContainerColor = colors.glassFill,
            focusedBorderColor = scheme.primary, unfocusedBorderColor = colors.glassStrokeTop,
            focusedLabelColor = scheme.primary, cursorColor = scheme.primary,
        ),
    )
}
