package cz.ptsndt.menu

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class MenuViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("pts_menu", 0)
    private val firebaseConfigured = FirebaseApp.getApps(application).isNotEmpty()
    private val auth = if (firebaseConfigured) FirebaseAuth.getInstance() else null
    private val db = if (firebaseConfigured) FirebaseFirestore.getInstance() else null
    private val _state = MutableStateFlow(UiState(userName = prefs.getString("name", "") ?: ""))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var selectionListener: ListenerRegistration? = null
    private var messageListener: ListenerRegistration? = null

    init {
        if (firebaseConfigured) authenticate()
        else _state.value = _state.value.copy(error = "Pro společné hvězdičky je potřeba doplnit Firebase konfiguraci.")
        refresh()
    }

    private fun authenticate() {
        val auth = auth ?: return
        val current = auth.currentUser
        if (current != null) {
            _state.value = _state.value.copy(userId = current.uid, firebaseReady = true)
            startListeningWhenReady()
            return
        }
        auth.signInAnonymously().addOnSuccessListener {
            _state.value = _state.value.copy(userId = it.user?.uid.orEmpty(), firebaseReady = true)
            startListeningWhenReady()
        }.addOnFailureListener {
            _state.value = _state.value.copy(error = "Firebase není připojen: ${it.localizedMessage}")
        }
    }

    fun setName(name: String) {
        val clean = name.trim().take(30)
        if (clean.isBlank()) return
        prefs.edit().putString("name", clean).apply()
        _state.value = _state.value.copy(userName = clean)
    }

    fun refresh() = loadDay(_state.value.dayOffset)

    fun nextDay() = loadDay(nextBusinessDayOffset(_state.value.dayOffset))

    fun previousDay() {
        if (_state.value.dayOffset > 0) loadDay(previousBusinessDayOffset(_state.value.dayOffset))
    }

    private fun nextBusinessDayOffset(current: Int): Int {
        var candidate = current + 1
        while (isWeekend(candidate)) candidate++
        return candidate
    }

    private fun previousBusinessDayOffset(current: Int): Int {
        var candidate = (current - 1).coerceAtLeast(0)
        while (candidate > 0 && isWeekend(candidate)) candidate--
        return candidate
    }

    private fun isWeekend(dayOffset: Int): Boolean {
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
        return calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
    }

    private fun loadDay(dayOffset: Int) {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { MenuApi.load(dayOffset) } }
                .onSuccess {
                    val previousDate = _state.value.menu?.date
                    if (dayOffset > 0 && previousDate == it.date) {
                        _state.value = _state.value.copy(loading = false, error = "Menu pro další den zatím server neposkytl.")
                    } else {
                        _state.value = _state.value.copy(loading = false, menu = it, dayOffset = dayOffset, selections = emptyList(), messages = emptyList())
                    }
                    startListeningWhenReady()
                }
                .onFailure {
                    _state.value = _state.value.copy(loading = false, error = "Menu se nepodařilo načíst: ${it.localizedMessage}")
                }
        }
    }

    private fun startListeningWhenReady() {
        val date = _state.value.menu?.date ?: return
        if (!_state.value.firebaseReady) return
        selectionListener?.remove()
        messageListener?.remove()
        val db = db ?: return
        selectionListener = db.collection("selections").whereEqualTo("date", date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _state.value = _state.value.copy(error = "Výběry se nepodařilo načíst: ${error.localizedMessage}")
                } else {
                    _state.value = _state.value.copy(selections = snapshot?.toObjects(Selection::class.java).orEmpty())
                }
            }
        messageListener = db.collection("messages").whereEqualTo("date", date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _state.value = _state.value.copy(error = "Vzkazy se nepodařilo načíst: ${error.localizedMessage}")
                } else {
                    _state.value = _state.value.copy(messages = snapshot?.toObjects(Message::class.java).orEmpty())
                }
            }
    }

    fun toggle(restaurant: Restaurant, item: MenuItem) {
        val s = _state.value
        if (!item.selectable || s.userName.isBlank() || s.userId.isBlank() || s.menu == null) return
        val documentId = "${s.menu.date}_${restaurant.id}_${item.id}_${s.userId}"
        val db = db ?: return
        val ref = db.collection("selections").document(documentId)
        val selected = s.selections.any { it.restaurantId == restaurant.id && it.itemId == item.id && it.userId == s.userId }
        if (selected) ref.delete() else ref.set(Selection(s.menu.date, restaurant.id, item.id, item.name, s.userId, s.userName))
    }

    fun select(restaurant: Restaurant, item: MenuItem) {
        val s = _state.value
        if (!item.selectable || s.userName.isBlank() || s.userId.isBlank() || s.menu == null) return
        val documentId = "${s.menu.date}_${restaurant.id}_${item.id}_${s.userId}"
        db?.collection("selections")?.document(documentId)
            ?.set(Selection(s.menu.date, restaurant.id, item.id, item.name, s.userId, s.userName))
    }

    fun saveMessage(text: String) {
        val s = _state.value
        val clean = text.trim()
        if (clean.isBlank() || s.userName.isBlank() || s.userId.isBlank() || s.menu == null) return
        val documentId = "${s.menu.date}_${s.userId}"
        db?.collection("messages")?.document(documentId)
            ?.set(Message(s.menu.date, s.userId, s.userName, clean, System.currentTimeMillis()))
    }

    fun deleteMessage() {
        val s = _state.value
        if (s.userId.isBlank() || s.menu == null) return
        db?.collection("messages")?.document("${s.menu.date}_${s.userId}")?.delete()
    }

    override fun onCleared() {
        selectionListener?.remove()
        messageListener?.remove()
        super.onCleared()
    }
}
