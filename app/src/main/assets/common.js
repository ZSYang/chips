let currentUser = {};
let allUsers = [];
var serverUrl = window.serverUrl || window.location.origin || 'http://192.168.1.100:8080';
var userId = localStorage.getItem('userId') || '';
if (userId == "") { userId = -1; }

function replaceUrl(val) {
    val = val.replace('http://localhost:8080', serverUrl);
    return val;
}

function showToast(message) {
    if (typeof Android !== 'undefined' && Android.showToast) {
        Android.showToast(message);
    } else {
        var t = document.createElement('div');
        t.className = 'toast';
        t.textContent = message;
        document.body.appendChild(t);
        setTimeout(function () { t.remove(); }, 2000);
    }
}

function log() {
    var parts = [];
    for (var i = 0; i < arguments.length; i++) parts.push(arguments[i]);
    var message = parts.join(' ');
    if (typeof Android !== 'undefined' && Android.log) {
        Android.log(message);
    } else {
        console.log(message);
    }
}

function showInitialAsAvatar(container, name) {
    container.innerHTML = '';
    var firstChar = name.charAt(0).toUpperCase();
    container.textContent = firstChar;
}

function updateUserAvatarDisplay() {
    var containerId = window.__pageMode === 'poker' ? 'pokerAvatarContainer' : 'userAvatarContainer';
    var container = document.getElementById(containerId);
    if (!container) return;
    container.innerHTML = '';
    if (currentUser && currentUser.avatarUrl && currentUser.avatarUrl.trim() !== '') {
        var img = document.createElement('img');
        img.src = replaceUrl(currentUser.avatarUrl) + '?t=' + new Date().getTime();
        img.alt = currentUser.name;
        img.style.width = '100%';
        img.style.height = '100%';
        img.style.borderRadius = '50%';
        img.style.objectFit = 'cover';
        img.style.objectPosition = 'center';
        img.onerror = function () { showInitialAsAvatar(container, currentUser.name); };
        container.appendChild(img);
    } else {
        showInitialAsAvatar(container, currentUser ? currentUser.name || 'U' : 'U');
    }
}

function selectAvatar() {
    if (typeof Android !== 'undefined') {
        Android.selectImage(userId);
        return;
    }
    var input = document.getElementById('avatarInput');
    if (input) { input.click(); }
    else { showToast("页面未加载完成"); }
}

function handleAvatarSelected(files) {
    var file = files[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) { showToast("请选择一张图片"); return; }
    var reader = new FileReader();
    reader.onload = function (e) {
        currentUser.avatarUrl = e.target.result;
        updateUserAvatarDisplay();
    };
    reader.readAsDataURL(file);
    uploadAvatar(file);
}

function uploadAvatar(file) {
    var formData = new FormData();
    formData.append('avatar', file);
    formData.append('userId', userId);
    fetch(serverUrl + '/api/upload-avatar', { method: 'POST', body: formData })
        .then(function (response) {
            if (response.ok) {
                response.json().then(function () {
                    showToast("上传成功");
                    loadUsers();
                });
            } else {
                response.text().then(function (t) { showToast("上传失败" + t); });
            }
        })
        .catch(function (error) {
            console.error('Upload error:', error);
            showToast("网络错误");
        });
}

function loadUsers() {
    if (typeof pokerUseMock !== 'undefined' && pokerUseMock) {
        currentUser = { id: 1, name: '张三', avatarUrl: '', personalScore: 1000, borrowScore: 0 };
        userId = 1;
        updateUserAvatarDisplay();
        var nameInputId = window.__pageMode === 'poker' ? 'pokerUserName' : 'userName';
        var nameEl = document.getElementById(nameInputId);
        if (nameEl && document.activeElement !== nameEl) nameEl.value = currentUser.name;
        var scoreElId = window.__pageMode === 'poker' ? 'pokerUserScore' : 'userScore';
        var scoreEl = document.getElementById(scoreElId);
        if (scoreEl) scoreEl.textContent = currentUser.personalScore;
        var borrowEl = document.getElementById('pokerUserBorrow');
        if (borrowEl) borrowEl.textContent = currentUser.borrowScore || 0;
        return;
    }
    fetch(serverUrl + '/api/user?userId=' + userId)
        .then(function (res) { return res.json(); })
        .then(function (user) {
            if (user == null) return;
            currentUser = user;
            userId = user.id;
            localStorage.setItem('userId', userId);
            updateUserAvatarDisplay();

            var nameInputId = window.__pageMode === 'poker' ? 'pokerUserName' : 'userName';
            var nameEl = document.getElementById(nameInputId);
            if (nameEl && document.activeElement !== nameEl) nameEl.value = currentUser.name;

            var scoreElId = window.__pageMode === 'poker' ? 'pokerUserScore' : 'userScore';
            var scoreEl = document.getElementById(scoreElId);
            if (scoreEl) scoreEl.textContent = currentUser.personalScore;

            var borrowEl = document.getElementById('pokerUserBorrow');
            if (borrowEl) borrowEl.textContent = currentUser.borrowScore || 0;
        })
        .catch(function (e) {
            if (typeof pokerUseMock === 'undefined' || !pokerUseMock) {
                showToast('加载失败' + e.message);
            }
        });
}

function setupUserNameInput(inputId) {
    var input = document.getElementById(inputId);
    if (!input) return;
    input.addEventListener('blur', function () {
        var newName = this.value.trim();
        if (!newName) { showToast('姓名不能为空'); return; }
        fetch(serverUrl + '/api/update', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ userId: userId, name: newName })
        }).then(function (response) {
            if (response.ok) {
                response.json().then(function () {
                    loadUsers();
                    if (typeof refreshLogs === 'function') refreshLogs();
                });
            } else {
                showToast('更新失败，请重试');
            }
        }).catch(function () {
            showToast('网络错误，无法上传');
        });
    });
}

function renderLogEntry(l) {
    var date = new Date(l.timestamp);
    var timeStr = String(date.getHours()).padStart(2, '0') + ':' +
        String(date.getMinutes()).padStart(2, '0') + ':' +
        String(date.getSeconds()).padStart(2, '0');
    var logItem = document.createElement('div');
    logItem.className = 'flex aCenter log';
    logItem.style.cssText = 'margin:8px 0;padding:6px;border-bottom:1px solid #eee;font-size:14px;height:auto;';

    var avatarHtml = l.avatarUrl
        ? '<img src="' + replaceUrl(l.avatarUrl) + '" alt="avatar" style="width:20px;height:20px;border-radius:50%;margin:0 6px;vertical-align:middle;">'
        : '<div style="width:20px;height:20px;background:#ccc;border-radius:50%;font-size:12px;color:#666;margin:0 6px;vertical-align:middle;" class="center">' + (l.userName ? l.userName.charAt(0) : 'U') + '</div>';

    logItem.innerHTML =
        '<span style="color:#666;font-size:12px;">' + timeStr + '</span>' +
        avatarHtml +
        '<strong>' + (l.userId == -1 ? "" : (l.userName || '未知用户')) + '</strong>' +
        '<span>' + (l.logMessage || '') + '</span>';

    return logItem;
}

function fetchAndRenderLogs(containerId, logFilter, userId, totalElId) {
    fetch(serverUrl + '/api/logs')
        .then(function (res) {
            if (!res.ok) throw new Error('网络错误');
            return res.json();
        })
        .then(function (data) {
            var total = data.total || 0;
            var totalEl = document.getElementById(totalElId);
            if (totalEl) totalEl.textContent = total;

            var logs = data.logs || [];
            var filteredLogs = logFilter === 'personal'
                ? logs.filter(function (l) { return l.userId == userId; })
                : logs;

            var container = document.getElementById(containerId);
            if (!container) return;
            container.innerHTML = '';
            if (filteredLogs.length === 0) { container.textContent = '暂无日志'; return; }

            filteredLogs.forEach(function (l) {
                container.appendChild(renderLogEntry(l));
            });
        })
        .catch(function (err) {
            console.error('加载日志失败:', err);
        });
}
