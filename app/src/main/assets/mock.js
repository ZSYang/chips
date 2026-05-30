var pokerUseMock = false;

var pokerMockState = {
    gameId: 'mock-001',
    roundIndex: 0,
    isActive: true,
    canNextRound: false,
    canSettle: false,
    totalPot: 0,
    players: [
        { userId: 1, name: '张三', avatarUrl: '', personalScore: 1000, borrowScore: 0, totalBet: 0, currentRoundBet: 0, folded: false, isAllIn: false, hasActedThisRound: false },
        { userId: 2, name: '李四', avatarUrl: '', personalScore: 1000, borrowScore: 0, totalBet: 0, currentRoundBet: 0, folded: false, isAllIn: false, hasActedThisRound: false },
        { userId: 3, name: '王五', avatarUrl: '', personalScore: 1000, borrowScore: 0, totalBet: 0, currentRoundBet: 0, folded: false, isAllIn: false, hasActedThisRound: false }
    ],
    sidePots: [],
    rounds: [{ roundIndex: 0, playerActions: { '1': '-', '2': '-', '3': '-' } }]
};

var pokerMockLogs = [
    { id: 1, userId: 1, userName: '张三', avatarUrl: '', logMessage: '系统初始化', timestamp: Date.now() - 30000 },
    { id: 2, userId: 2, userName: '李四', avatarUrl: '', logMessage: '系统初始化', timestamp: Date.now() - 20000 },
    { id: 3, userId: 3, userName: '王五', avatarUrl: '', logMessage: '系统初始化', timestamp: Date.now() - 10000 }
];

function pokerEnableMock(reason) {
    pokerUseMock = true;
    if(typeof log!=='undefined')log('Mock模式已启用: ' + reason);
    showToast('Mock模式已启用: ' + reason);
}

function pokerMockAction(action, userId, amount) {
    if (!pokerUseMock) return;
    var me = pokerMockState.players.find(function (p) { return p.userId === userId; });
    if (!me) return;

    if (action === 'bet' && amount > 0) {
        me.personalScore -= amount;
        me.currentRoundBet += amount;
        me.totalBet += amount;
        me.hasActedThisRound = true;
        pokerMockState.totalPot += amount;
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '下注 ' + amount + ' 积分', timestamp: Date.now() });
    } else if (action === 'reclaim' && amount > 0) {
        var reclaim = Math.min(amount, me.currentRoundBet);
        me.personalScore += reclaim;
        me.currentRoundBet -= reclaim;
        me.totalBet -= reclaim;
        if (me.currentRoundBet <= 0) {
            me.currentRoundBet = 0;
            me.isAllIn = false;
            me.hasActedThisRound = false;
        }
        pokerMockState.totalPot -= reclaim;
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '收回 ' + reclaim + ' 积分', timestamp: Date.now() });
    } else if (action === 'check') {
        me.hasActedThisRound = true;
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '过牌', timestamp: Date.now() });
    } else if (action === 'allin') {
        var allInAmount = me.personalScore;
        me.personalScore = 0;
        me.totalBet += allInAmount;
        me.currentRoundBet += allInAmount;
        me.isAllIn = true;
        me.hasActedThisRound = true;
        pokerMockState.totalPot += allInAmount;
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '梭哈 ' + allInAmount + ' 积分', timestamp: Date.now() });
    } else if (action === 'borrow' && amount > 0) {
        me.personalScore += amount;
        me.borrowScore = (me.borrowScore || 0) + amount;
        if (typeof currentUser !== 'undefined') {
            currentUser.personalScore = me.personalScore;
            currentUser.borrowScore = me.borrowScore;
        }
        showToast('借贷 ' + amount + ' 积分成功（Mock）');
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '借贷 ' + amount + ' 积分', timestamp: Date.now() });
    } else if (action === 'fold') {
        me.folded = true;
        pokerMockLogs.unshift({ id: Date.now(), userId: userId, userName: me.name, avatarUrl: '', logMessage: '弃牌', timestamp: Date.now() });
    }

    pokerMockState.rounds[0].playerActions[String(userId)] =
        me.folded ? '弃牌' :
        (me.currentRoundBet > 0 && me.isAllIn) ? me.currentRoundBet + '(梭哈)' :
        (me.currentRoundBet > 0) ? String(me.currentRoundBet) :
        me.hasActedThisRound ? '过' : '-';

    pokerRefreshUI();
}

function pokerMockNewGame() {
    if (!pokerUseMock) return;
    pokerMockState.players.forEach(function(p) {
        if (p.totalBet > 0) {
            p.personalScore += p.totalBet;
            pokerMockLogs.unshift({ id: Date.now(), userId: p.userId, userName: p.name, avatarUrl: '', logMessage: '退还下注 ' + p.totalBet + ' 积分', timestamp: Date.now() });
        }
        p.totalBet = 0;
        p.currentRoundBet = 0;
        p.folded = false;
        p.isAllIn = false;
        p.hasActedThisRound = false;
    });
    pokerMockState.totalPot = 0;
    pokerMockState.roundIndex = 0;
    pokerMockState.isActive = true;
    pokerMockState.canNextRound = false;
    pokerMockState.canSettle = false;
    pokerMockState.sidePots = [];
    pokerMockState.rounds = [{ roundIndex: 0, playerActions: {'1': '-', '2': '-', '3': '-'} }];
    pokerMockLogs.unshift({ id: Date.now(), userId: -1, userName: '系统', avatarUrl: '', logMessage: '新牌局开始', timestamp: Date.now() });
    pokerRefreshUI();
    showToast('新牌局已开始（Mock）');
}

