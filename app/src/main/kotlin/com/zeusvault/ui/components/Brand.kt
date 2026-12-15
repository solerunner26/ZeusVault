package com.zeusvault.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeusvault.R

/** The Zeus Vault mark: the wallet with the lightning Z. */
@Composable
fun ZeusMark(size: Dp = 48.dp, modifier: Modifier = Modifier) =
    Image(painterResource(R.drawable.zv_mark), "Zeus Vault", modifier.size(size))

/** The full logo with the ZeusVault wordmark. */
@Composable
fun ZeusLogo(size: Dp = 160.dp, modifier: Modifier = Modifier) =
    Image(painterResource(R.drawable.zv_logo), "Zeus Vault logo", modifier.size(size))
