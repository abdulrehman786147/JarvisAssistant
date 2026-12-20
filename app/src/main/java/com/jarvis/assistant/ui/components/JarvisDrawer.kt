package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class DrawerEntry(
    val title: String,
    val icon: ImageVector,
    val opensSettings: Boolean = false,
    val highlighted: Boolean = false
)

/**
 * Contents of the left navigation drawer matching the redesigned Jarvis space theme:
 * centered atom logo + "JARVIS AI" header, menu list with "Settings & Permissions"
 * highlighted, a Dark Mode switch and a copyright footer.
 */
@Composable
fun JarvisDrawerContent(
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOtherItem: (String) -> Unit
) {
    val entries = listOf(
        DrawerEntry("New Chat", Icons.Filled.Chat),
        DrawerEntry("Settings & Permissions", Icons.Filled.Settings, opensSettings = true, highlighted = true),
        DrawerEntry("Profile & Account", Icons.Filled.Person, opensSettings = true),
        DrawerEntry("Privacy & Security", Icons.Filled.Lock, opensSettings = true),
        DrawerEntry("Saved Workspaces", Icons.Filled.Folder),
        DrawerEntry("Usage & Insights", Icons.Filled.BarChart),
        DrawerEntry("Voice & Audio Settings", Icons.Filled.Mic, opensSettings = true),
        DrawerEntry("Connected Integrations", Icons.Filled.Link),
        DrawerEntry("Help & Support", Icons.Filled.Help)
    )

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF071026),
                        Color(0xFF0A0A24),
                        Color(0xFF050A18)
                    )
                )
            )
            .padding(horizontal = 14.dp)
    ) {
        // Close (X) at top-right
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 6.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0x221E293B))
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close menu",
                    tint = Color(0xFFB6C4DA),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Header: logo + JARVIS AI + status
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AtomLogo(logoSize = 66.dp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "JARVIS",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    letterSpacing = 1.5.sp
                )
                Text(
                    " AI",
                    color = Color(0xFFB388FF),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    letterSpacing = 1.5.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4ADE80))
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "v1.0.0  •  Active",
                    color = Color(0xFF4ADE80),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF18284A))
        )

        // Menu list (scrollable on small screens)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            entries.forEach { entry ->
                DrawerItemRow(
                    entry = entry,
                    onClick = {
                        when {
                            entry.title == "New Chat" -> onNewChat()
                            entry.opensSettings -> onOpenSettings()
                            else -> onOtherItem(entry.title)
                        }
                    }
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF18284A))
        )

        // Dark mode switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.DarkMode,
                contentDescription = null,
                tint = Color(0xFFB388FF),
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "Dark Mode",
                color = Color(0xFFE2E8F0),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = darkMode,
                onCheckedChange = onDarkModeChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFF22D3EE),
                    uncheckedThumbColor = Color(0xFF94A3B8),
                    uncheckedTrackColor = Color(0xFF1E293B),
                    uncheckedBorderColor = Color(0xFF334155)
                )
            )
        }

        // Footer
        Text(
            text = "Jarvis AI © 2026",
            color = Color(0xFF64748B),
            fontSize = 11.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 14.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun DrawerItemRow(
    entry: DrawerEntry,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val selected = entry.highlighted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0x3322D3EE), Color(0x2E8B5CF6), Color(0x11EC4899))
                            )
                        )
                        .border(1.dp, Color(0x5522D3EE), shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            tint = if (selected) Color(0xFF67E8F9) else Color(0xFF93A4BE),
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.title,
            color = if (selected) Color.White else Color(0xFFCBD5E1),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
