package com.lcurase.chips.server

fun calculateSidePots(players: List<PlayerState>): List<SidePot> {
    val activePlayers = players.filter { !it.folded }
    if (activePlayers.isEmpty()) return emptyList()

    val sorted = activePlayers.sortedBy { it.totalBet }

    var lastBet = 0
    val remainingPlayers = sorted.toMutableList()
    val pots = mutableListOf<SidePot>()
    var potIndex = 0

    while (remainingPlayers.isNotEmpty()) {
        val minBet = remainingPlayers.first().totalBet
        val potSize = (minBet - lastBet) * remainingPlayers.size
        if (potSize > 0) {
            pots.add(
                SidePot(
                    potIndex = potIndex,
                    amount = potSize,
                    eligibleUserIds = remainingPlayers.map { it.userId }
                )
            )
            potIndex++
        }
        lastBet = minBet
        remainingPlayers.removeAll { it.totalBet == minBet }
    }
    return pots
}

fun canGoNextRound(players: List<PlayerState>): Boolean {
    val nonFoldedNonAllIn = players.filter { !it.folded && !it.isAllIn }
    if (nonFoldedNonAllIn.size < 2) return false
    val firstBet = nonFoldedNonAllIn.first().currentRoundBet
    return nonFoldedNonAllIn.all { it.currentRoundBet == firstBet }
}

fun canSettleGame(players: List<PlayerState>): Boolean {
    val nonFolded = players.filter { !it.folded }
    if (nonFolded.size <= 1) return true
    if (nonFolded.all { it.isAllIn }) return true
    val firstBet = nonFolded.first().currentRoundBet
    return nonFolded.all { it.currentRoundBet == firstBet }
}

fun resetHasActedForActivePlayers(
    players: MutableList<PlayerState>,
    excludeUserId: Long
) {
    players.forEach { p ->
        if (p.userId != excludeUserId && !p.folded && !p.isAllIn) {
            p.hasActedThisRound = false
        }
    }
}

fun makeRoundSnapshot(gameState: GameState): RoundSnapshot {
    return RoundSnapshot(
        roundIndex = gameState.roundIndex,
        playersSnapshot = gameState.players.map {
            PlayerState(
                userId = it.userId,
                totalBet = it.totalBet,
                currentRoundBet = it.currentRoundBet,
                folded = it.folded,
                isAllIn = it.isAllIn,
                hasActedThisRound = it.hasActedThisRound
            )
        }
    )
}

fun computeBetAmount(
    personalScore: Int,
    totalBet: Int,
    requestedAmount: Int
): Int {
    val remaining = personalScore - totalBet
    return if (requestedAmount >= remaining) remaining else requestedAmount
}

fun dividePot(potAmount: Int, winnerCount: Int): List<Int> {
    val each = potAmount / winnerCount
    var remainder = potAmount - each * winnerCount
    return List(winnerCount) { i ->
        if (i == 0) each + remainder.also { remainder = 0 } else each
    }
}
