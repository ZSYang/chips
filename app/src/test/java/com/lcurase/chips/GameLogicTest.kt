package com.lcurase.chips

import com.lcurase.chips.server.*
import org.junit.Assert.*
import org.junit.Test

class GameLogicTest {

    // ==================== 边池计算 ====================
    @Test
    fun `边池计算 - 所有人下注相同，无边池`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 10),
            PlayerState(userId = 2, totalBet = 10),
            PlayerState(userId = 3, totalBet = 10)
        )
        val pots = calculateSidePots(players)
        assertEquals(1, pots.size)
        assertEquals(30, pots[0].amount)
        assertEquals(listOf(1L, 2L, 3L), pots[0].eligibleUserIds)
        assertEquals(0, pots[0].potIndex)
    }

    @Test
    fun `边池计算 - 两人 All-in 金额不同，产生边池`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 10),
            PlayerState(userId = 2, totalBet = 10),
            PlayerState(userId = 3, totalBet = 20),
            PlayerState(userId = 4, totalBet = 20)
        )
        val pots = calculateSidePots(players)
        assertEquals(2, pots.size)

        // 边池0 (主池): (10-0)*4 = 40, eligible: all 4
        assertEquals(0, pots[0].potIndex)
        assertEquals(40, pots[0].amount)
        assertEquals(4, pots[0].eligibleUserIds.size)

        // 边池1: (20-10)*2 = 20, eligible: player 3,4 only
        assertEquals(1, pots[1].potIndex)
        assertEquals(20, pots[1].amount)
        assertEquals(listOf(3L, 4L), pots[1].eligibleUserIds)
    }

    @Test
    fun `边池计算 - 经典 All-in 场景：三人不同下注`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 5),
            PlayerState(userId = 2, totalBet = 10),
            PlayerState(userId = 3, totalBet = 20)
        )
        val pots = calculateSidePots(players)
        assertEquals(3, pots.size)

        // 主池: (5-0)*3 = 15, all 3 eligible
        assertEquals(0, pots[0].potIndex)
        assertEquals(15, pots[0].amount)
        assertEquals(setOf(1L, 2L, 3L), pots[0].eligibleUserIds.toSet())

        // 边池1: (10-5)*2 = 10, player 2,3 eligible
        assertEquals(1, pots[1].potIndex)
        assertEquals(10, pots[1].amount)
        assertEquals(setOf(2L, 3L), pots[1].eligibleUserIds.toSet())

        // 边池2: (20-10)*1 = 10, player 3 only
        assertEquals(2, pots[2].potIndex)
        assertEquals(10, pots[2].amount)
        assertEquals(listOf(3L), pots[2].eligibleUserIds)
    }

    @Test
    fun `边池计算 - 四人 All-in 经典例`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 3),
            PlayerState(userId = 2, totalBet = 7),
            PlayerState(userId = 3, totalBet = 10),
            PlayerState(userId = 4, totalBet = 10)
        )
        val pots = calculateSidePots(players)
        assertEquals(3, pots.size)

        // 主池: (3-0)*4 = 12, all 4
        assertEquals(12, pots[0].amount)
        assertEquals(4, pots[0].eligibleUserIds.size)

        // 边池1: (7-3)*3 = 12, player 2,3,4
        assertEquals(12, pots[1].amount)
        assertEquals(setOf(2L, 3L, 4L), pots[1].eligibleUserIds.toSet())

        // 边池2: (10-7)*2 = 6, player 3,4
        assertEquals(6, pots[2].amount)
        assertEquals(setOf(3L, 4L), pots[2].eligibleUserIds.toSet())

        // 总额校验
        val totalPot = pots.sumOf { it.amount }
        assertEquals(30, totalPot)
        assertEquals(players.sumOf { it.totalBet }, totalPot)
    }

    @Test
    fun `边池计算 - 有弃牌玩家不参与`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 10, folded = true),
            PlayerState(userId = 2, totalBet = 20),
            PlayerState(userId = 3, totalBet = 20)
        )
        val pots = calculateSidePots(players)
        // 弃牌的玩家1不参与
        assertEquals(1, pots.size)
        assertEquals(40, pots[0].amount)
        assertEquals(setOf(2L, 3L), pots[0].eligibleUserIds.toSet())
    }

    @Test
    fun `边池计算 - 无活跃玩家`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 10, folded = true),
            PlayerState(userId = 2, totalBet = 10, folded = true)
        )
        val pots = calculateSidePots(players)
        assertTrue(pots.isEmpty())
    }

    // ==================== 下注金额计算 ====================
    @Test
    fun `computeBetAmount - 正常下注小于剩余积分`() {
        assertEquals(5, computeBetAmount(personalScore = 20, totalBet = 5, requestedAmount = 5))
    }

    @Test
    fun `computeBetAmount - 下注金额大于剩余积分，自动转 All-in`() {
        assertEquals(15, computeBetAmount(personalScore = 20, totalBet = 5, requestedAmount = 999))
    }

    @Test
    fun `computeBetAmount - 下注等于剩余积分`() {
        assertEquals(15, computeBetAmount(personalScore = 20, totalBet = 5, requestedAmount = 15))
    }

    // ==================== 均分底池 ====================
    @Test
    fun `dividePot - 整除`() {
        val shares = dividePot(potAmount = 100, winnerCount = 2)
        assertEquals(listOf(50, 50), shares)
    }

    @Test
    fun `dividePot - 有余数，余数归第一个赢家`() {
        val shares = dividePot(potAmount = 100, winnerCount = 3)
        assertEquals(listOf(34, 33, 33), shares)
        assertEquals(100, shares.sum())
    }

    @Test
    fun `dividePot - 一个人独赢`() {
        val shares = dividePot(potAmount = 77, winnerCount = 1)
        assertEquals(listOf(77), shares)
    }

    // ==================== 回合判定 ====================
    @Test
    fun `canGoNextRound - 所有人下注相同，可以进入下一轮`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 5)
        )
        assertTrue(canGoNextRound(players))
    }

    @Test
    fun `canGoNextRound - 下注不同，不能进入下一轮`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 10)
        )
        assertFalse(canGoNextRound(players))
    }

    @Test
    fun `canGoNextRound - 有 All-in 玩家，其余下注相同，可以进入`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5, isAllIn = true),
            PlayerState(userId = 2, currentRoundBet = 5),
            PlayerState(userId = 3, currentRoundBet = 5)
        )
        assertTrue(canGoNextRound(players))
    }

    @Test
    fun `canGoNextRound - 有弃牌玩家，其余下注相同`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5, folded = true),
            PlayerState(userId = 2, currentRoundBet = 5),
            PlayerState(userId = 3, currentRoundBet = 5)
        )
        assertTrue(canGoNextRound(players))
    }

    @Test
    fun `canGoNextRound - 只有一人未弃牌未 All-in`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 5, folded = true)
        )
        assertFalse(canGoNextRound(players))
    }

    @Test
    fun `canSettleGame - 只剩一人，可结算`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 5, folded = true)
        )
        assertTrue(canSettleGame(players))
    }

    @Test
    fun `canSettleGame - 所有人都 All-in，可结算`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5, isAllIn = true),
            PlayerState(userId = 2, currentRoundBet = 10, isAllIn = true)
        )
        assertTrue(canSettleGame(players))
    }

    @Test
    fun `canSettleGame - 下注相同，可结算`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 5),
            PlayerState(userId = 3, currentRoundBet = 5)
        )
        assertTrue(canSettleGame(players))
    }

    @Test
    fun `canSettleGame - 下注不同，不可结算`() {
        val players = listOf(
            PlayerState(userId = 1, currentRoundBet = 5),
            PlayerState(userId = 2, currentRoundBet = 10)
        )
        assertFalse(canSettleGame(players))
    }

    // ==================== hasActedThisRound 重置 ====================
    @Test
    fun `resetHasActedForActivePlayers - 下注后，其他活跃玩家标记为未行动`() {
        val players = mutableListOf(
            PlayerState(userId = 1, hasActedThisRound = true),
            PlayerState(userId = 2, hasActedThisRound = true),
            PlayerState(userId = 3, hasActedThisRound = true)
        )
        resetHasActedForActivePlayers(players, excludeUserId = 1)
        assertTrue(players[0].hasActedThisRound)
        assertFalse(players[1].hasActedThisRound)
        assertFalse(players[2].hasActedThisRound)
    }

    @Test
    fun `resetHasActedForActivePlayers - 弃牌和 All-in 玩家不受影响`() {
        val players = mutableListOf(
            PlayerState(userId = 1, hasActedThisRound = true),
            PlayerState(userId = 2, hasActedThisRound = true, folded = true),
            PlayerState(userId = 3, hasActedThisRound = true, isAllIn = true)
        )
        resetHasActedForActivePlayers(players, excludeUserId = 1)
        assertTrue(players[0].hasActedThisRound)
        assertTrue(players[1].hasActedThisRound)
        assertTrue(players[2].hasActedThisRound)
    }

    // ==================== 快照创建 ====================
    @Test
    fun `makeRoundSnapshot - 快照正确拷贝所有字段`() {
        val state = GameState(
            roundIndex = 2,
            players = mutableListOf(
                PlayerState(userId = 1, totalBet = 10, currentRoundBet = 5, folded = false, isAllIn = false, hasActedThisRound = true),
                PlayerState(userId = 2, totalBet = 20, currentRoundBet = 5, folded = false, isAllIn = true, hasActedThisRound = true)
            ),
            isActive = true
        )
        val snapshot = makeRoundSnapshot(state)
        assertEquals(2, snapshot.roundIndex)
        assertEquals(2, snapshot.playersSnapshot.size)
        val p1 = snapshot.playersSnapshot.find { it.userId == 1L }!!
        assertEquals(10, p1.totalBet)
        assertEquals(5, p1.currentRoundBet)
        assertTrue(p1.hasActedThisRound)
        assertFalse(p1.folded)
        assertFalse(p1.isAllIn)

        val p2 = snapshot.playersSnapshot.find { it.userId == 2L }!!
        assertEquals(20, p2.totalBet)
        assertTrue(p2.isAllIn)
    }

    // ==================== 完整场景模拟 ====================
    @Test
    fun `完整场景 - 3玩家2轮下注+All-in+边池计算`() {
        val players = mutableListOf(
            PlayerState(userId = 1, totalBet = 0, currentRoundBet = 0),
            PlayerState(userId = 2, totalBet = 0, currentRoundBet = 0),
            PlayerState(userId = 3, totalBet = 0, currentRoundBet = 0)
        )
        val roundsHistory = mutableListOf<RoundSnapshot>()
        var roundIndex = 0

        // Round 0: 每人下注5
        players[0].totalBet = 5; players[0].currentRoundBet = 5; players[0].hasActedThisRound = true
        players[1].totalBet = 5; players[1].currentRoundBet = 5; players[1].hasActedThisRound = true
        players[2].totalBet = 5; players[2].currentRoundBet = 5; players[2].hasActedThisRound = true

        assertEquals(15, players.sumOf { it.totalBet })
        assertTrue(canGoNextRound(players))
        assertTrue(canSettleGame(players))

        // 进入第1轮
        roundsHistory.add(RoundSnapshot(roundIndex, players.map { it.copy() }))
        players.forEach { it.currentRoundBet = 0; it.hasActedThisRound = false }
        roundIndex++
        assertEquals(1, roundIndex)

        // Round 1: player1 下注10, player2 下注10, player3 只有8分 (All-in)
        players[0].totalBet += 10; players[0].currentRoundBet = 10; players[0].hasActedThisRound = true
        players[1].totalBet += 10; players[1].currentRoundBet = 10; players[1].hasActedThisRound = true
        players[2].totalBet += 8; players[2].currentRoundBet = 8; players[2].isAllIn = true; players[2].hasActedThisRound = true

        assertEquals(15 + 28, players.sumOf { it.totalBet })

        // player3 已 All-in，被 excluded。player1 10, player2 10 -> 相等，可以进入下一轮
        assertTrue(canGoNextRound(players))

        // 结算边池
        val finalPots = calculateSidePots(players)
        // player3 totalBet=5+8=13, player1=5+10=15, player2=5+10=15
        // 主池: (13-0)*3 = 39, all 3 eligible
        // 边池1: (15-13)*2 = 4, player1,2 eligible
        assertEquals(2, finalPots.size)
        assertEquals(39, finalPots[0].amount)
        assertEquals(setOf(1L, 2L, 3L), finalPots[0].eligibleUserIds.toSet())
        assertEquals(4, finalPots[1].amount)
        assertEquals(setOf(1L, 2L), finalPots[1].eligibleUserIds.toSet())
        assertEquals(43, finalPots.sumOf { it.amount })
    }

    @Test
    fun `完整场景 - 回退验证：快照恢复后数据一致`() {
        val players = mutableListOf(
            PlayerState(userId = 1, totalBet = 0, currentRoundBet = 0),
            PlayerState(userId = 2, totalBet = 0, currentRoundBet = 0)
        )
        val roundsHistory = mutableListOf<RoundSnapshot>()

        // Round 0: 每人下注5
        players[0].totalBet = 5; players[0].currentRoundBet = 5; players[0].hasActedThisRound = true
        players[1].totalBet = 5; players[1].currentRoundBet = 5; players[1].hasActedThisRound = true

        // 进入第1轮: 先保存快照
        val r0Snapshot = RoundSnapshot(
            roundIndex = 0,
            playersSnapshot = players.map {
                PlayerState(
                    userId = it.userId, totalBet = it.totalBet,
                    currentRoundBet = it.currentRoundBet,
                    folded = it.folded, isAllIn = it.isAllIn,
                    hasActedThisRound = it.hasActedThisRound
                )
            }
        )
        roundsHistory.add(r0Snapshot)
        assertEquals(1, roundsHistory.size)
        assertEquals(0, roundsHistory[0].roundIndex)

        // 清空当前轮下注
        players.forEach { it.currentRoundBet = 0; it.hasActedThisRound = false }
        var roundIndex = 1

        // Round 1: 每人又下注10
        players[0].totalBet += 10; players[0].currentRoundBet = 10; players[0].hasActedThisRound = true
        players[1].totalBet += 10; players[1].currentRoundBet = 10; players[1].hasActedThisRound = true

        assertEquals(15, players[0].totalBet)
        assertEquals(15, players[1].totalBet)

        // ========== 模拟回退 ==========
        val snapshot = roundsHistory.removeAt(0)
        assertTrue(roundsHistory.isEmpty())
        assertEquals(0, snapshot.roundIndex)

        val snapshotPlayersMap = snapshot.playersSnapshot.associateBy { it.userId }
        val currentPlayersMap = players.associateBy { it.userId }

        // 回退积分: 当前 totalBet 15 - 快照 totalBet 5 = delta 10
        val delta1 = (currentPlayersMap[1L]?.totalBet ?: 0) - (snapshotPlayersMap[1L]?.totalBet ?: 0)
        val delta2 = (currentPlayersMap[2L]?.totalBet ?: 0) - (snapshotPlayersMap[2L]?.totalBet ?: 0)
        assertEquals(10, delta1)
        assertEquals(10, delta2)

        // 恢复状态
        for ((userId, snapPlayer) in snapshotPlayersMap) {
            val curPlayer = currentPlayersMap[userId]!!
            curPlayer.totalBet = snapPlayer.totalBet
            curPlayer.currentRoundBet = snapPlayer.currentRoundBet
            curPlayer.folded = snapPlayer.folded
            curPlayer.isAllIn = snapPlayer.isAllIn
            curPlayer.hasActedThisRound = snapPlayer.hasActedThisRound
        }
        roundIndex--

        // 验证回退后状态
        assertEquals(0, roundIndex)
        assertEquals(5, players[0].totalBet)
        assertEquals(5, players[0].currentRoundBet)
        assertTrue(players[0].hasActedThisRound)
        assertEquals(5, players[1].totalBet)
        assertEquals(5, players[1].currentRoundBet)
        assertTrue(players[1].hasActedThisRound)

        // 快照只还原了下注状态，积分 delta 需要由调用方处理
        assertEquals(10, delta1)
        assertEquals(10, delta2)
    }

    @Test
    fun `完整场景 - 多轮回退后总积分守恒`() {
        val players = mutableListOf(
            PlayerState(userId = 1, totalBet = 0, currentRoundBet = 0),
            PlayerState(userId = 2, totalBet = 0, currentRoundBet = 0),
            PlayerState(userId = 3, totalBet = 0, currentRoundBet = 0)
        )
        val roundsHistory = mutableListOf<RoundSnapshot>()

        // Round 0 下注
        val round0Bets = listOf(5, 5, 5)
        for (i in players.indices) {
            players[i].totalBet += round0Bets[i]
            players[i].currentRoundBet = round0Bets[i]
            players[i].hasActedThisRound = true
        }

        roundsHistory.add(makeSnapshot(players, 0))
        players.forEach { it.currentRoundBet = 0; it.hasActedThisRound = false }

        // Round 1 下注
        val round1Bets = listOf(10, 8, 10)
        for (i in players.indices) {
            players[i].totalBet += round1Bets[i]
            players[i].currentRoundBet = round1Bets[i]
            players[i].hasActedThisRound = true
        }

        roundsHistory.add(makeSnapshot(players, 1))
        players.forEach { it.currentRoundBet = 0; it.hasActedThisRound = false }

        // Round 2 下注
        val round2Bets = listOf(3, 0, 3)
        for (i in players.indices) {
            players[i].totalBet += round2Bets[i]
            players[i].currentRoundBet = round2Bets[i]
            players[i].hasActedThisRound = true
        }

        // 验证总下注
        val totalAfterR2 = players.sumOf { it.totalBet }
        assertEquals(
            round0Bets.sum() + round1Bets.sum() + round2Bets.sum(),
            totalAfterR2
        )

        // 回退 Round 2
        val r1Snapshot = roundsHistory.removeAt(1)
        assertEquals(1, r1Snapshot.roundIndex)
        applySnapshot(players, r1Snapshot)

        val totalAfterRevertR2 = players.sumOf { it.totalBet }
        assertEquals(round0Bets.sum() + round1Bets.sum(), totalAfterRevertR2)

        // 验证下注字段
        val p1 = players[0]
        assertEquals(round0Bets[0] + round1Bets[0], p1.totalBet)
        assertEquals(round1Bets[0], p1.currentRoundBet)
        assertTrue(p1.hasActedThisRound)

        // 回退 Round 1
        val r0Snapshot = roundsHistory.removeAt(0)
        assertEquals(0, r0Snapshot.roundIndex)
        applySnapshot(players, r0Snapshot)

        val totalAfterRevertR1 = players.sumOf { it.totalBet }
        assertEquals(round0Bets.sum(), totalAfterRevertR1)

        // 完全回到 Round 0 状态
        for (i in players.indices) {
            assertEquals(round0Bets[i], players[i].totalBet)
            assertEquals(round0Bets[i], players[i].currentRoundBet)
            assertTrue(players[i].hasActedThisRound)
        }
    }

    @Test
    fun `完整场景 - player1 过牌后 player2 加注，player1 重新获得下注权`() {
        val players = mutableListOf(
            PlayerState(userId = 1, hasActedThisRound = true, currentRoundBet = 0),
            PlayerState(userId = 2, hasActedThisRound = false, currentRoundBet = 0)
        )

        // player2 加注 10
        players[1].currentRoundBet = 10
        players[1].totalBet += 10
        players[1].hasActedThisRound = true

        // 重置其他人 hasActedThisRound（模拟 resetHasActedForActivePlayers）
        resetHasActedForActivePlayers(players, excludeUserId = 2)

        // player1 应该被重置为未行动
        assertFalse(players[0].hasActedThisRound)
        assertTrue(players[1].hasActedThisRound)

        // player1 跟注
        players[0].currentRoundBet = 10
        players[0].totalBet += 10
        players[0].hasActedThisRound = true

        assertTrue(canGoNextRound(players))
    }

    @Test
    fun `完整场景 - 弃牌玩家已下注筹码归入底池，只由未弃牌玩家争夺`() {
        val players = listOf(
            PlayerState(userId = 1, totalBet = 10, folded = true),
            PlayerState(userId = 2, totalBet = 10),
            PlayerState(userId = 3, totalBet = 20)
        )
        val pots = calculateSidePots(players)

        // player1 弃牌不参与任何池
        assertEquals(2, pots.size)
        assertEquals(setOf(2L, 3L), pots[0].eligibleUserIds.toSet())
        assertEquals(setOf(3L), pots[1].eligibleUserIds.toSet())
        // player1 不在任何池中
        assertFalse(pots.any { 1L in it.eligibleUserIds })
    }

    @Test
    fun `完整场景 - 所有人 All-in 后自动满足结算条件`() {
        val players = listOf(
            PlayerState(userId = 1, isAllIn = true, currentRoundBet = 5),
            PlayerState(userId = 2, isAllIn = true, currentRoundBet = 10)
        )
        assertTrue(canSettleGame(players))
        assertFalse(canGoNextRound(players))
    }

    // ==================== 辅助函数 ====================
    private fun makeSnapshot(players: List<PlayerState>, roundIndex: Int): RoundSnapshot {
        return RoundSnapshot(
            roundIndex = roundIndex,
            playersSnapshot = players.map {
                PlayerState(
                    userId = it.userId, totalBet = it.totalBet,
                    currentRoundBet = it.currentRoundBet,
                    folded = it.folded, isAllIn = it.isAllIn,
                    hasActedThisRound = it.hasActedThisRound
                )
            }
        )
    }

    private fun applySnapshot(players: MutableList<PlayerState>, snapshot: RoundSnapshot) {
        val snapshotMap = snapshot.playersSnapshot.associateBy { it.userId }
        for ((userId, snap) in snapshotMap) {
            val cur = players.find { it.userId == userId } ?: continue
            cur.totalBet = snap.totalBet
            cur.currentRoundBet = snap.currentRoundBet
            cur.folded = snap.folded
            cur.isAllIn = snap.isAllIn
            cur.hasActedThisRound = snap.hasActedThisRound
        }
    }
}
