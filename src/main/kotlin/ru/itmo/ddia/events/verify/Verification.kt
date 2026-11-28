package ru.itmo.ddia.events.verify

import java.time.Instant
import java.util.UUID

data class VerifiedEvent(
    val eventId: UUID,
    val userId: String,
    val seq: Long,
)

data class StoredEvent(
    val eventId: UUID,
    val userId: String,
    val seq: Long,
    val processedAt: Instant,
)

data class UserReport(
    val userId: String,
    val sinkEvents: Int,
    val dltEvents: Int,
    val missingSequences: List<LongRange>,
    val orderViolations: Long,
)

data class VerificationReport(
    val users: List<UserReport>,
) {
    val usersWithGaps: Int get() = users.count { it.missingSequences.isNotEmpty() }
    val missingSequences: Long get() = users.sumOf { user -> user.missingSequences.sumOf { it.last - it.first + 1 } }
    val orderViolations: Long get() = users.sumOf { it.orderViolations }
}

object EventChecks {
    fun analyze(stored: Collection<StoredEvent>, deadLetters: Collection<VerifiedEvent>): VerificationReport {
        // Crash after a DLT send but before the source commit may produce the same DLT event twice
        val distinctDeadLetters = deadLetters.distinctBy { it.eventId }
        val storedByUser = stored.groupBy { it.userId }
        val dltByUser = distinctDeadLetters.groupBy { it.userId }
        val userIds = (storedByUser.keys + dltByUser.keys).sorted()

        val users =
            userIds.map { userId ->
                val userStored = storedByUser[userId].orEmpty()
                val userDlt = dltByUser[userId].orEmpty()
                val sequences = userStored.mapTo(mutableSetOf()) { it.seq }
                userDlt.mapTo(sequences) { it.seq }
                UserReport(
                    userId = userId,
                    sinkEvents = userStored.size,
                    dltEvents = userDlt.size,
                    missingSequences = missingSequences(sequences),
                    orderViolations = countOrderViolations(userStored),
                )
            }
        return VerificationReport(users)
    }

    private fun missingSequences(sequences: Set<Long>): List<LongRange> {
        if (sequences.isEmpty()) return emptyList()
        require(sequences.all { it >= 1 }) { "Event seq values must start at 1" }

        val missing = mutableListOf<LongRange>()
        var expected = 1L
        for (actual in sequences.sorted()) {
            if (actual > expected) missing += expected..(actual - 1)
            expected = actual + 1
        }
        return missing
    }

    /** Counts pairs with earlier.processedAt < later.processedAt but earlier.seq > later.seq */
    private fun countOrderViolations(events: Collection<StoredEvent>): Long {
        if (events.size < 2) return 0
        val sortedByTime = events.sortedBy { it.processedAt }
        val compressedSeq = sortedByTime.map { it.seq }.distinct().sorted()
        val fenwick = LongArray(compressedSeq.size + 1)
        var alreadySeen = 0L
        var violations = 0L
        var groupStart = 0

        while (groupStart < sortedByTime.size) {
            var groupEnd = groupStart + 1
            while (groupEnd < sortedByTime.size && sortedByTime[groupEnd].processedAt == sortedByTime[groupStart].processedAt) {
                groupEnd++
            }

            // Query the whole equal-timestamp group before adding any of it: equal time is not "later"
            for (index in groupStart until groupEnd) {
                val seqIndex = compressedSeq.binarySearch(sortedByTime[index].seq) + 1
                violations += alreadySeen - prefixSum(fenwick, seqIndex)
            }
            for (index in groupStart until groupEnd) {
                val seqIndex = compressedSeq.binarySearch(sortedByTime[index].seq) + 1
                increment(fenwick, seqIndex)
            }
            alreadySeen += groupEnd - groupStart
            groupStart = groupEnd
        }
        return violations
    }

    private fun prefixSum(tree: LongArray, index: Int): Long {
        var current = index
        var result = 0L
        while (current > 0) {
            result += tree[current]
            current -= current and -current
        }
        return result
    }

    private fun increment(tree: LongArray, index: Int) {
        var current = index
        while (current < tree.size) {
            tree[current]++
            current += current and -current
        }
    }
}