package app.nava.sms.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.nava.core.SenderNormalizer
import app.nava.sms.NavaApp
import app.nava.sms.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Destination(val screen: String = "inbox", val address: String = "", val folder: String = "inbox", val targetMessageId: Long? = null, val returnScreen: String? = null)
class NavaViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as NavaApp
    val repo = app.repository
    val settings = app.settings
    val preferences = settings.flow.stateIn(viewModelScope,SharingStarted.Eagerly,Preferences())
    val senders = repo.senderEntries.stateIn(viewModelScope,SharingStarted.Eagerly,emptyList())
    val mmsCount = repo.dao.mmsCount().stateIn(viewModelScope,SharingStarted.Eagerly,0)
    val destination = MutableStateFlow(Destination())
    val defaultRole = MutableStateFlow(repo.isDefault())
    val smsPermission = MutableStateFlow(repo.permitted(android.Manifest.permission.READ_SMS))
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val draft = MutableStateFlow("")
    // Draft text changes should not rebuild every conversation in a large inbox.
    private val listingMeta = repo.conversationMeta.map { metas ->
        metas.mapValues { (_, meta) -> if(meta.draft.isEmpty()) meta else meta.copy(draft="") }
    }.distinctUntilChanged()
    val conversations = combine(repo.messages,listingMeta,repo.contacts) { messages, metas, contacts ->
        messages.groupBy { it.key }.map { (key,items) ->
            val address = items.maxBy { it.date }.address
            Conversation(key,address,contacts[key]?.name ?: address,contacts[key]?.photo,items,metas[key] ?: ConversationMeta(key))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope,SharingStarted.Eagerly,emptyList())
    fun run(block: suspend () -> Unit) { viewModelScope.launch(Dispatchers.IO) { try { block() } catch(e: Exception) { error.value=e.message ?: "Something went wrong." } } }
    fun refresh() {
        defaultRole.value = repo.isDefault(); smsPermission.value = repo.permitted(android.Manifest.permission.READ_SMS)
        run { repo.refresh(); repo.refreshContacts(); repo.startInitialHistoryScan() }
    }
    fun navigate(screen: String) { saveDraft(); destination.value=Destination(screen) }
    fun openChat(address: String,folder: String = "inbox",initialDraft: String = "",targetMessageId: Long? = null,returnScreen: String? = null) {
        saveDraft()
        destination.value = Destination("chat",address,folder,targetMessageId,returnScreen)
        draft.value = initialDraft.ifEmpty { repo.conversationMeta.value[SenderNormalizer.key(address)]?.draft.orEmpty() }
    }
    fun details() { destination.value = destination.value.copy(screen="details") }
    fun back() {
        val d=destination.value
        saveDraft()
        destination.value = when(d.screen) {
            "chat" -> Destination(d.returnScreen ?: d.folder)
            "details", "links", "theme" -> d.copy(screen="chat")
            "trusted", "blocked" -> Destination("protection")
            "protection", "appearance", "privacy", "notifications" -> Destination("settings")
            else -> Destination()
        }
    }
    fun saveDraft() {
        val d=destination.value
        if(d.screen == "chat" && d.address.isNotEmpty()) {
            val text = draft.value
            run { repo.updateConversation(SenderNormalizer.key(d.address)) { it.copy(draft=text) } }
        }
    }
    fun send(address: String,sim: Int) {
        if(busy.value) return
        val body=draft.value
        busy.value=true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.send(address,body,sim)
                draft.value=""
                repo.updateConversation(SenderNormalizer.key(address)) { it.copy(draft="", archived=false, sim=sim) }
            } catch(e: Exception) { error.value=e.message }
            finally { busy.value=false }
        }
    }
}
