package app.localwealth.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Maps the icon names stored on categories to Material icons. */
object CategoryIcons {
    private val map: Map<String, ImageVector> = mapOf(
        "restaurant" to Icons.Outlined.Restaurant, "local_grocery_store" to Icons.Outlined.LocalGroceryStore,
        "delivery_dining" to Icons.Outlined.DeliveryDining, "local_cafe" to Icons.Outlined.LocalCafe,
        "directions_car" to Icons.Outlined.DirectionsCar, "local_gas_station" to Icons.Outlined.LocalGasStation,
        "local_taxi" to Icons.Outlined.LocalTaxi, "train" to Icons.Outlined.Train, "local_parking" to Icons.Outlined.LocalParking,
        "shopping_bag" to Icons.Outlined.ShoppingBag, "checkroom" to Icons.Outlined.Checkroom, "devices" to Icons.Outlined.Devices,
        "shopping_cart" to Icons.Outlined.ShoppingCart, "receipt_long" to Icons.AutoMirrored.Outlined.ReceiptLong,
        "bolt" to Icons.Outlined.Bolt, "wifi" to Icons.Outlined.Wifi, "water_drop" to Icons.Outlined.WaterDrop,
        "live_tv" to Icons.Outlined.LiveTv, "home" to Icons.Outlined.Home, "key" to Icons.Outlined.Key,
        "handyman" to Icons.Outlined.Handyman, "favorite" to Icons.Outlined.FavoriteBorder, "medication" to Icons.Outlined.Medication,
        "stethoscope" to Icons.Outlined.MedicalServices, "fitness_center" to Icons.Outlined.FitnessCenter, "movie" to Icons.Outlined.Movie,
        "theaters" to Icons.Outlined.Theaters, "subscriptions" to Icons.Outlined.Subscriptions, "sports_esports" to Icons.Outlined.SportsEsports,
        "flight" to Icons.Outlined.Flight, "hotel" to Icons.Outlined.Hotel, "directions_bus" to Icons.Outlined.DirectionsBus,
        "school" to Icons.Outlined.School, "spa" to Icons.Outlined.Spa, "card_giftcard" to Icons.Outlined.CardGiftcard,
        "account_balance" to Icons.Outlined.AccountBalance, "shield" to Icons.Outlined.Shield, "gavel" to Icons.Outlined.Gavel,
        "account_balance_wallet" to Icons.Outlined.AccountBalanceWallet, "request_quote" to Icons.Outlined.RequestQuote,
        "trending_up" to Icons.AutoMirrored.Outlined.TrendingUp, "show_chart" to Icons.AutoMirrored.Outlined.ShowChart,
        "candlestick_chart" to Icons.Outlined.CandlestickChart, "savings" to Icons.Outlined.Savings, "diamond" to Icons.Outlined.Diamond,
        "local_atm" to Icons.Outlined.LocalAtm, "category" to Icons.Outlined.Category, "work" to Icons.Outlined.Work,
        "storefront" to Icons.Outlined.Storefront, "percent" to Icons.Outlined.Percent, "currency_exchange" to Icons.Outlined.CurrencyExchange,
        "add_card" to Icons.Outlined.AddCard, "sync_alt" to Icons.Outlined.SyncAlt, "credit_card" to Icons.Outlined.CreditCard,
    )

    fun forName(name: String?): ImageVector = name?.let(map::get) ?: Icons.Outlined.Category
}

@Composable
fun CategoryBadge(icon: String?, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(CategoryIcons.forName(icon), contentDescription = null, modifier = Modifier.size(size * 0.5f), tint = MaterialTheme.colorScheme.onSurface)
    }
}
