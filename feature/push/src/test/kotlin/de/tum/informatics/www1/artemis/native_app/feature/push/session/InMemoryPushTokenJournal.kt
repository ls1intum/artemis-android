package de.tum.informatics.www1.artemis.native_app.feature.push.session

class InMemoryPushTokenJournal(private val events: MutableList<String> = mutableListOf()) : PushTokenJournal {
    val outstanding = mutableMapOf<String, MutableSet<String>>()
    val tainted = mutableSetOf<String>()
    var mutation: TokenMutation? = null

    override suspend fun recordOutstandingUnsubscribe(tokenHash: String, operationId: String) {
        events += "record:$operationId"
        outstanding.getOrPut(tokenHash) { mutableSetOf() } += operationId
    }

    override suspend fun acknowledgeUnsubscribe(tokenHash: String, operationId: String) {
        outstanding[tokenHash]?.remove(operationId)
        if (outstanding[tokenHash].isNullOrEmpty()) outstanding.remove(tokenHash)
    }

    override suspend fun markTainted(tokenHash: String) {
        events += "tainted:$tokenHash"
        tainted += tokenHash
    }

    override suspend fun outstandingUnsubscribes(): Map<String, Set<String>> = outstanding.mapValues { it.value.toSet() }

    override suspend fun taintedTokenHashes(): Set<String> = tainted.toSet()

    override suspend fun writeTokenMutation(mutation: TokenMutation) {
        events += "mutation:${mutation.type}"
        this.mutation = mutation
    }

    override suspend fun clearTokenMutation() {
        events += "mutationDone"
        mutation = null
    }

    override suspend fun tokenMutation(): TokenMutation? = mutation
}
