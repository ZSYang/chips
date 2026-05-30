package com.lcurase.chips.server

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.lcurase.chips.util.com.lcurase.chips.data.AppDatabase
import com.lcurase.chips.util.com.lcurase.chips.data.Record
import com.lcurase.chips.util.com.lcurase.chips.data.User
import kotlinx.coroutines.runBlocking
import kotlin.math.abs

data class PlayerState(
    val userId: Long,
    var totalBet: Int = 0,
    var currentRoundBet: Int = 0,
    var folded: Boolean = false,
    var isAllIn: Boolean = false,
    var hasActedThisRound: Boolean = false,
    var isInactive: Boolean = false
)

data class RoundSnapshot(
    val roundIndex: Int,
    val playersSnapshot: List<PlayerState>
)

data class GameState(
    val gameId: String = "default",
    var roundIndex: Int = 0,
    var players: MutableList<PlayerState> = mutableListOf(),
    val roundsHistory: MutableList<RoundSnapshot> = mutableListOf(),
    var isActive: Boolean = false
)

data class SidePot(
    val potIndex: Int,
    val amount: Int,
    val eligibleUserIds: List<Long>
)

data class GamePlayerResponse(
    val userId: Long,
    val name: String,
    val avatarUrl: String,
    val personalScore: Int,
    val borrowScore: Int,
    val totalBet: Int,
    val currentRoundBet: Int,
    val folded: Boolean,
    val isAllIn: Boolean,
    val hasActedThisRound: Boolean,
    val isInactive: Boolean
)

data class SidePotResponse(
    val potIndex: Int,
    val amount: Int,
    val eligibleUserIds: List<Long>,
    val eligibleNames: List<String>
)

data class GameStateResponse(
    val gameId: String,
    val roundIndex: Int,
    val isActive: Boolean,
    val players: List<GamePlayerResponse>,
    val sidePots: List<SidePotResponse>,
    val totalPot: Int,
    val canNextRound: Boolean,
    val canSettle: Boolean,
    val rounds: List<RoundDisplayData>
)

data class RoundDisplayData(
    val roundIndex: Int,
    val playerActions: Map<String, String>
)

data class SettleSidePot(
    val potIndex: Int,
    val winnerIds: List<Long>
)

data class SettleRequest(
    val sidePots: List<SettleSidePot>
)

class GameException(message: String) : Exception(message)

class GameManager(private val context: Context) {

    private val userDao = AppDatabase.getUserDatabase(context).userDao()
    private val recordDao = AppDatabase.getUserDatabase(context).recordDao()
    private val prefs: SharedPreferences = context.getSharedPreferences("poker_game", Context.MODE_PRIVATE)
    private val gson = Gson()

    private var gameState: GameState = GameState()

    init {
        loadState()
    }

    @Synchronized
    fun initGame(): GameStateResponse {
        val users = runBlocking { userDao.getUsersSync() }

        gameState = GameState(
            players = users.map { PlayerState(userId = it.id) }.toMutableList(),
            isActive = true
        )
        persistState()
        addGameLog(-1, "牌局已初始化，${users.size} 名玩家参与")
        return buildResponse()
    }

    @Synchronized
    fun getState(): GameStateResponse {
        return buildResponse()
    }

    @Synchronized
    fun bet(userId: Long, amount: Int): GameStateResponse {
        requireActive()
        val player = findPlayer(userId)

        require(!player.folded) { "已弃牌，无法下注" }
        require(!player.isAllIn) { "已梭哈，无法下注" }
        require(!player.isInactive) { "未参与牌局，无法下注" }
        require(amount > 0) { "下注金额必须大于0" }

        val user = getUser(userId)
        val remaining = user.personalScore
        require(remaining > 0) { "积分不足，无法下注" }

        val actualBet = if (amount >= remaining) remaining else amount

        runBlocking {
            userDao.update(user.copy(personalScore = user.personalScore - actualBet))
        }

        player.totalBet += actualBet
        player.currentRoundBet += actualBet
        player.hasActedThisRound = true
        if (actualBet >= remaining) {
            player.isAllIn = true
        }

        resetHasActedForActivePlayers(userId)

        val logMsg = if (player.isAllIn) "梭哈下注 $actualBet" else "下注 $actualBet"
        addGameLog(userId, logMsg, -actualBet)
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun reclaim(userId: Long, amount: Int): GameStateResponse {
        requireActive()
        val player = findPlayer(userId)

        require(!player.folded) { "已弃牌，无法收回下注" }
        require(!player.isInactive) { "未参与牌局，无法收回下注" }
        require(amount > 0) { "收回金额必须大于0" }
        require(amount <= player.currentRoundBet) { "收回金额不能超过本轮下注额" }

        val user = getUser(userId)
        runBlocking {
            userDao.update(user.copy(personalScore = user.personalScore + amount))
        }

        player.totalBet -= amount
        player.currentRoundBet -= amount
        if (player.currentRoundBet <= 0) {
            player.currentRoundBet = 0
            player.hasActedThisRound = false
            player.isAllIn = false
        }

        addGameLog(userId, "收回下注 $amount", amount)
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun check(userId: Long): GameStateResponse {
        requireActive()
        val player = findPlayer(userId)

        require(!player.folded) { "已弃牌，无法过牌" }
        require(!player.isAllIn) { "已梭哈，无法过牌" }
        require(!player.isInactive) { "未参与牌局，无法过牌" }

        player.hasActedThisRound = true

        addGameLog(userId, "过牌")
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun allIn(userId: Long): GameStateResponse {
        requireActive()
        val player = findPlayer(userId)

        require(!player.folded) { "已弃牌，无法梭哈" }
        require(!player.isAllIn) { "已梭哈，不能重复操作" }
        require(!player.isInactive) { "未参与牌局，无法梭哈" }

        val user = getUser(userId)
        val remaining = user.personalScore
        require(remaining > 0) { "已无剩余积分，无法梭哈" }

        runBlocking {
            userDao.update(user.copy(personalScore = user.personalScore - remaining))
        }

        player.totalBet += remaining
        player.currentRoundBet += remaining
        player.hasActedThisRound = true
        player.isAllIn = true

        resetHasActedForActivePlayers(userId)

        addGameLog(userId, "梭哈下注 $remaining", -remaining)
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun fold(userId: Long): GameStateResponse {
        requireActive()
        val player = findPlayer(userId)

        require(!player.folded) { "已经弃牌" }
        require(!player.isAllIn) { "已梭哈的玩家不能弃牌" }
        require(!player.isInactive) { "未参与牌局，无法弃牌" }

        player.folded = true
        player.hasActedThisRound = true

        addGameLog(userId, "弃牌")
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun nextRound(): GameStateResponse {
        requireActive()
        require(canGoNextRound()) { "还有玩家未跟注到相同金额，无法进入下一轮" }

        val snapshot = RoundSnapshot(
            roundIndex = gameState.roundIndex,
            playersSnapshot = gameState.players.map {
                PlayerState(
                    userId = it.userId,
                    totalBet = it.totalBet,
                    currentRoundBet = it.currentRoundBet,
                    folded = it.folded,
                    isAllIn = it.isAllIn,
                    hasActedThisRound = it.hasActedThisRound,
                    isInactive = it.isInactive
                )
            }
        )
        gameState.roundsHistory.add(snapshot)

        gameState.players.forEach {
            if (!it.isInactive && !it.folded && !it.isAllIn && !it.hasActedThisRound && it.currentRoundBet == 0) {
                it.isInactive = true
            }
            it.currentRoundBet = 0
            it.hasActedThisRound = false
        }
        gameState.roundIndex++

        addGameLog(-1, "进入第 ${gameState.roundIndex} 轮")
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun prevRound(): GameStateResponse {
        requireActive()
        require(gameState.roundIndex > 0) { "已经在第0轮，无法回退" }
        require(gameState.roundsHistory.isNotEmpty()) { "无历史记录可回退" }

        val snapshot = gameState.roundsHistory.removeAt(gameState.roundsHistory.size - 1)
        require(snapshot.roundIndex == gameState.roundIndex - 1) { "历史记录异常，无法回退" }

        val currentPlayersMap = gameState.players.associateBy { it.userId }
        val snapshotPlayersMap = snapshot.playersSnapshot.associateBy { it.userId }

        for ((userId, snapPlayer) in snapshotPlayersMap) {
            val curPlayer = currentPlayersMap[userId]
            val curTotalBet = curPlayer?.totalBet ?: 0
            val delta = curTotalBet - snapPlayer.totalBet

            if (delta > 0) {
                val user = getUser(userId)
                runBlocking {
                    userDao.update(user.copy(personalScore = user.personalScore + delta))
                }
            }

            if (curPlayer != null) {
                curPlayer.totalBet = snapPlayer.totalBet
                curPlayer.currentRoundBet = snapPlayer.currentRoundBet
                curPlayer.folded = snapPlayer.folded
                curPlayer.isAllIn = snapPlayer.isAllIn
                curPlayer.hasActedThisRound = snapPlayer.hasActedThisRound
            }
        }

        gameState.players.removeAll { p -> snapshotPlayersMap[p.userId] == null }

        gameState.roundIndex--

        addGameLog(-1, "回退到第 ${gameState.roundIndex} 轮")
        persistState()
        return buildResponse()
    }

    @Synchronized
    fun settle(request: SettleRequest): GameStateResponse {
        requireActive()
        require(canSettleGame()) { "当前不满足结算条件" }

        val sidePots = calculateSidePots()

        val submittedPots = request.sidePots
        require(submittedPots.isNotEmpty()) { "请至少为一个边池选择赢家" }

        val validUserIds = gameState.players
            .filter { !it.folded }
            .map { it.userId }
            .toSet()

        for (submitted in submittedPots) {
            require(submitted.potIndex in sidePots.indices) {
                "边池索引 ${submitted.potIndex} 无效"
            }
            val pot = sidePots[submitted.potIndex]
            require(submitted.winnerIds.isNotEmpty()) {
                "边池 ${submitted.potIndex} 必须至少选择一个赢家"
            }
            for (wid in submitted.winnerIds) {
                require(wid in pot.eligibleUserIds) {
                    "玩家 $wid 不在边池 ${submitted.potIndex} 的可赢取名单中"
                }
            }
        }

        val settlementLogs = mutableListOf<String>()

        for (submitted in submittedPots) {
            val pot = sidePots[submitted.potIndex]
            val winnerCount = submitted.winnerIds.size
            val each = pot.amount / winnerCount
            var remainder = pot.amount - each * winnerCount

            for ((i, wid) in submitted.winnerIds.withIndex()) {
                val winAmount = if (i == 0) each + remainder else each
                if (i == 0) remainder = 0

                val user = getUser(wid)
                runBlocking {
                    userDao.update(user.copy(personalScore = user.personalScore + winAmount))
                }

                val potLabel = if (pot.potIndex == 0) "主池" else "边池${pot.potIndex}"
                settlementLogs.add("赢得 $potLabel ${winAmount}分")
                addGameLog(wid, "赢得 $potLabel ${winAmount}分", winAmount)
            }
        }

        gameState = GameState()
        persistState()

        addGameLog(-1, "牌局已结算：${settlementLogs.joinToString("，")}")

        return buildResponse()
    }

    @Synchronized
    fun removePlayer(userId: Long): GameStateResponse {
        requireActive()
        val idx = gameState.players.indexOfFirst { it.userId == userId }
        require(idx >= 0) { "玩家不在牌局中" }
        val player = gameState.players[idx]
        require(!player.folded && !player.isAllIn && !player.isInactive && player.totalBet == 0 && player.currentRoundBet == 0) { "玩家已操作，无法移出" }
        gameState.players.removeAt(idx)
        addGameLog(-1, "玩家已从牌局中移出")
        persistState()
        return buildResponse()
    }

fun newGame(): GameStateResponse {
        val users = runBlocking { userDao.getUsersSync() }

        gameState.players.forEach { p ->
            if (p.totalBet > 0) {
                val user = getUser(p.userId)
                runBlocking {
                    userDao.update(user.copy(personalScore = user.personalScore + p.totalBet))
                }
                addGameLog(p.userId, "退还下注 ${p.totalBet} 积分", p.totalBet)
            }
        }

        gameState = GameState(
            players = users.map { PlayerState(userId = it.id) }.toMutableList(),
            isActive = true
        )
        persistState()
        addGameLog(-1, "新牌局开始，${users.size} 名玩家参与")
        return buildResponse()
    }

    private fun requireActive() {
        require(gameState.isActive) { "当前没有活跃牌局" }
    }

    private fun findPlayer(userId: Long): PlayerState {
        return gameState.players.find { it.userId == userId }
            ?: throw GameException("玩家 $userId 不在当前牌局中")
    }

    private fun getUser(userId: Long): User {
        return runBlocking { userDao.getUserById(userId) }
            ?: throw GameException("用户 $userId 不存在")
    }

    private fun buildResponse(): GameStateResponse {
        val users = runBlocking { userDao.getUsersSync() }.associateBy { it.id }
        val sidePots = if (gameState.isActive) calculateSidePots() else emptyList()

        val playerResponses = gameState.players.map { p ->
            val u = users[p.userId]
            GamePlayerResponse(
                userId = p.userId,
                name = u?.name ?: "未知用户",
                avatarUrl = u?.avatarUrl ?: "",
                personalScore = u?.personalScore ?: 0,
                borrowScore = u?.borrowScore ?: 0,
                totalBet = p.totalBet,
                currentRoundBet = p.currentRoundBet,
                folded = p.folded,
                isAllIn = p.isAllIn,
                hasActedThisRound = p.hasActedThisRound,
                isInactive = p.isInactive
            )
        }

        val rounds = buildRoundsDisplay()

        val sidePotResponses = sidePots.map { sp ->
            val names = sp.eligibleUserIds.map { uid -> users[uid]?.name ?: "未知" }
            SidePotResponse(
                potIndex = sp.potIndex,
                amount = sp.amount,
                eligibleUserIds = sp.eligibleUserIds,
                eligibleNames = names
            )
        }

        val totalPot = gameState.players.sumOf { it.totalBet }

        return GameStateResponse(
            gameId = gameState.gameId,
            roundIndex = gameState.roundIndex,
            isActive = gameState.isActive,
            players = playerResponses,
            sidePots = sidePotResponses,
            totalPot = totalPot,
            canNextRound = gameState.isActive && canGoNextRound(),
            canSettle = gameState.isActive && canSettleGame(),
            rounds = rounds
        )
    }

    private fun buildRoundsDisplay(): List<RoundDisplayData> {
        val result = mutableListOf<RoundDisplayData>()

        for (snapshot in gameState.roundsHistory) {
            val actions = mutableMapOf<String, String>()
            for (sp in snapshot.playersSnapshot) {
                val action = when {
                    sp.folded -> "弃牌"
                    sp.currentRoundBet > 0 && sp.isAllIn -> "${sp.currentRoundBet}(梭哈)"
                    sp.currentRoundBet > 0 -> "${sp.currentRoundBet}"
                    sp.isAllIn -> "0(梭哈)"
                    sp.isInactive -> "未参与"
                    !sp.hasActedThisRound -> "未参与"
                    else -> "过"
                }
                actions[sp.userId.toString()] = action
            }
            result.add(RoundDisplayData(snapshot.roundIndex, actions))
        }

        if (gameState.isActive && gameState.roundIndex >= 0) {
            val currentActions = mutableMapOf<String, String>()
            for (p in gameState.players) {
                val action = when {
                    p.folded -> "弃牌"
                    p.currentRoundBet > 0 && p.isAllIn -> "${p.currentRoundBet}(梭哈)"
                    p.currentRoundBet > 0 -> "${p.currentRoundBet}"
                    p.isAllIn -> "0(梭哈)"
                    p.isInactive -> "未参与"
                    p.hasActedThisRound -> "过"
                    else -> "-"
                }
                currentActions[p.userId.toString()] = action
            }
            result.add(RoundDisplayData(gameState.roundIndex, currentActions))
        }

        return result
    }

    private fun calculateSidePots(): List<SidePot> = com.lcurase.chips.server.calculateSidePots(gameState.players)

    private fun resetHasActedForActivePlayers(excludeUserId: Long) {
        com.lcurase.chips.server.resetHasActedForActivePlayers(gameState.players, excludeUserId)
    }

    private fun canGoNextRound(): Boolean = com.lcurase.chips.server.canGoNextRound(gameState.players)

    private fun canSettleGame(): Boolean = com.lcurase.chips.server.canSettleGame(gameState.players)

    private fun persistState() {
        val json = gson.toJson(gameState)
        prefs.edit().putString("game_state", json).apply()
    }

    private fun loadState() {
        val json = prefs.getString("game_state", null) ?: return
        try {
            gameState = gson.fromJson(json, GameState::class.java)
        } catch (e: Exception) {
            gameState = GameState()
        }
    }

    private fun addGameLog(userId: Long, logMessage: String, spent: Int = 0) {
        val pot = gameState.players.sumOf { it.totalBet }
        runBlocking {
            recordDao.insert(
                Record(
                    uid = userId,
                    spent = spent,
                    total = pot,
                    logMessage = logMessage
                )
            )
        }
    }
    fun clearGame() {
        gameState = GameState()
        prefs.edit().remove("game_state").apply()
    }
}
