package za.co.aftrhrs.calls

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.*

internal object TelecomCalls {
    private const val ID = "aftrhrs_call_id"
    private val connections = mutableMapOf<String, AftrhrsConnection>()
    private fun manager(context: Context) = context.getSystemService(TelecomManager::class.java)
    private fun handle(context: Context) = PhoneAccountHandle(ComponentName(context, AftrhrsConnectionService::class.java), "aftrhrs")
    private val address = Uri.fromParts("sip", "aftrhrs", null)
    fun register(context: Context) {
        runCatching { manager(context).registerPhoneAccount(PhoneAccount.builder(handle(context), "AFTRHRS")
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED).addSupportedUriScheme(PhoneAccount.SCHEME_SIP).build()) }
    }
    fun incoming(context: Context, invite: CallInvite) = runCatching {
        manager(context).addNewIncomingCall(handle(context), Bundle().apply {
            putString(ID, invite.id); putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, address)
        }); true
    }.getOrDefault(false)
    fun outgoing(context: Context, invite: CallInvite) = runCatching {
        manager(context).placeCall(address, Bundle().apply {
            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle(context))
            putBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS, Bundle().apply { putString(ID, invite.id) })
        }); true
    }.getOrDefault(false)
    fun id(request: ConnectionRequest): String? = request.extras?.let {
        it.getString(ID) ?: it.getBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS)?.getString(ID)
    }
    fun create(context: Context, request: ConnectionRequest, incoming: Boolean): Connection {
        val id = id(request)
        val call = NativeCalls.current.value
        if (id == null || call?.invite?.id != id || call.incoming != incoming) return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
        return AftrhrsConnection(context, id).apply {
            connectionProperties = Connection.PROPERTY_SELF_MANAGED
            setAudioModeIsVoip(true)
            setAddress(address, TelecomManager.PRESENTATION_RESTRICTED)
            setCallerDisplayName("AFTRHRS member", TelecomManager.PRESENTATION_ALLOWED)
            if (incoming) setRinging() else setDialing()
            connections[id] = this
        }
    }
    fun active(id: String) { connections[id]?.setActive() }
    fun finish(id: String, reason: String) {
        connections.remove(id)?.apply { setDisconnected(DisconnectCause(if (reason == "declined") DisconnectCause.REJECTED else DisconnectCause.LOCAL)); destroy() }
    }
    fun speaker(id: String, enabled: Boolean) {
        connections[id]?.setAudioRoute(if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE)
    }
}

class AftrhrsConnectionService : ConnectionService() {
    override fun onCreateIncomingConnection(account: PhoneAccountHandle?, request: ConnectionRequest): Connection = TelecomCalls.create(this, request, true)
    override fun onCreateOutgoingConnection(account: PhoneAccountHandle?, request: ConnectionRequest): Connection = TelecomCalls.create(this, request, false)
    override fun onCreateIncomingConnectionFailed(account: PhoneAccountHandle?, request: ConnectionRequest) { TelecomCalls.id(request)?.let(NativeCalls::telecomRejected) }
    override fun onCreateOutgoingConnectionFailed(account: PhoneAccountHandle?, request: ConnectionRequest) { TelecomCalls.id(request)?.let(NativeCalls::telecomRejected) }
}
internal class AftrhrsConnection(private val context: Context, private val id: String) : Connection() {
    override fun onShowIncomingCallUi() = NativeCalls.showIncoming(id)
    override fun onAnswer() { CallActivity.open(context, id, true) }
    override fun onAnswer(videoState: Int) = onAnswer()
    override fun onReject() = NativeCalls.hangUp(id)
    override fun onDisconnect() = NativeCalls.hangUp(id)
    override fun onAbort() = NativeCalls.hangUp(id)
    override fun onCallAudioStateChanged(state: CallAudioState) = NativeCalls.systemAudio(state.isMuted)
}
