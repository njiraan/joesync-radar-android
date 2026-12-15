package com.joesync.radar.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class RadarDestination(
    val route: String,
    val label: String
)

@Composable
fun RadarBottomNavigation(
    selectedRoute: String,
    onNavigate: (String) -> Unit
) {
    val destinations = listOf(
        Triple("chat", "Home", Icons.Outlined.Home),
        Triple("discover", "Discover", Icons.Outlined.Explore),
        Triple("cvs", "My CVs", Icons.Outlined.Description),
        Triple("saved", "Applications", Icons.Outlined.WorkOutline),
        Triple("profile", "Profile", Icons.Outlined.Person)
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        destinations.forEach { (route, label, icon) ->
            NavigationBarItem(
                selected = selectedRoute == route ||
                    (route == "discover" && selectedRoute == "chat"),
                onClick = { onNavigate(route) },
                icon = { androidx.compose.material3.Icon(icon, contentDescription = label) },
                label = { Text(label, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}

@Composable
fun CvWorkspaceLanding(
    onCreateCv: () -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenApplications: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("My CVs", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Create a master CV, tailor a version to a role, and keep your application documents together.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your CV workspace", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Your saved CVs and versions will appear here once loaded from your private workspace.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onCreateCv, modifier = Modifier.fillMaxWidth()) {
                    Text("Create a CV")
                }
            }
        }
        OutlinedButton(onClick = onOpenDocuments, modifier = Modifier.fillMaxWidth()) {
            Text("Saved documents and cover letters")
        }
        OutlinedButton(onClick = onOpenApplications, modifier = Modifier.fillMaxWidth()) {
            Text("Track applications")
        }
    }
}
