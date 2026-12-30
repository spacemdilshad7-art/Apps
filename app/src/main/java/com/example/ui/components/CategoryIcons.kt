package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

object CategoryIcons {
    val availableKeys: List<String> = listOf(
        "restaurant", "local_gas_station", "shopping_bag", "medical_services",
        "bolt", "smartphone", "wifi", "directions_bus",
        "home", "apartment", "account_balance", "school",
        "person", "work", "trending_up", "store",
        "laptop", "savings", "category", "more_horiz"
    )

    val paletteHexes: List<Long> = listOf(
        0xFF0F5C4D, 0xFF0D7A52, 0xFF1565C0, 0xFF3949AB,
        0xFF6A1B9A, 0xFF8E24AA, 0xFFC53030, 0xFFE65100,
        0xFFB45309, 0xFF00838F, 0xFF5D4037, 0xFF455A64
    )

    fun resolve(key: String?): ImageVector = when (key) {
        "restaurant" -> Icons.Rounded.Restaurant
        "local_gas_station" -> Icons.Rounded.LocalGasStation
        "shopping_bag" -> Icons.Rounded.ShoppingBag
        "medical_services" -> Icons.Rounded.MedicalServices
        "bolt" -> Icons.Rounded.Bolt
        "smartphone" -> Icons.Rounded.Smartphone
        "wifi" -> Icons.Rounded.Wifi
        "directions_bus" -> Icons.Rounded.DirectionsBus
        "home" -> Icons.Rounded.Home
        "apartment" -> Icons.Rounded.Apartment
        "account_balance" -> Icons.Rounded.AccountBalance
        "school" -> Icons.Rounded.School
        "person" -> Icons.Rounded.Person
        "work" -> Icons.Rounded.Work
        "trending_up" -> Icons.Rounded.TrendingUp
        "store" -> Icons.Rounded.Store
        "laptop" -> Icons.Rounded.Laptop
        "savings" -> Icons.Rounded.Savings
        "more_horiz" -> Icons.Rounded.MoreHoriz
        else -> Icons.Rounded.Category
    }
}
