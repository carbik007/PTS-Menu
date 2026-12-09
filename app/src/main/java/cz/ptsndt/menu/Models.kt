package cz.ptsndt.menu

data class MenuItem(val name: String, val price: String?, val id: String, val selectable: Boolean = true)
data class Restaurant(
    val id: String,
    val name: String,
    val address: String,
    val distance: String,
    val sourceUrl: String,
    val items: List<MenuItem>,
    val note: String?
)
data class MenuData(val date: String, val updatedAt: String, val restaurants: List<Restaurant>)
data class Selection(
    val date: String = "",
    val restaurantId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val userId: String = "",
    val userName: String = ""
)

data class Message(
    val date: String = "",
    val userId: String = "",
    val userName: String = "",
    val text: String = "",
    val updatedAt: Long = 0L
)

data class UiState(
    val loading: Boolean = true,
    val menu: MenuData? = null,
    val selections: List<Selection> = emptyList(),
    val messages: List<Message> = emptyList(),
    val userName: String = "",
    val userId: String = "",
    val error: String? = null,
    val firebaseReady: Boolean = false,
    val dayOffset: Int = 0
)
