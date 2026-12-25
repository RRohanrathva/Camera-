package com.hdrcam.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ProcessingRing(thumbnail: Bitmap?, stage: String?, count: Int, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(80.dp)) {
        Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(50.dp).clip(CircleShape).background(Color(0xFF222222)).clickable(onClick = onClick)) {
                thumbnail?.let {
                    Image(it.asImageBitmap(), "Gallery", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            if (stage != null) CircularProgressIndicator(modifier = Modifier.size(60.dp), color = Accent)
        }
        Text(if(stage==null) "" else "$count · $stage", fontSize = 10.sp, maxLines = 1)
    }
}
