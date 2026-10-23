/**
 * Tableau de bord du moniteur.
 *
 * Deux sources de donnees :
 *  - GET /api/dashboard : instantane consolide, rafraichi periodiquement ;
 *  - GET /api/events/stream (SSE) : flux d'evenements pousse par le moniteur.
 */
const MAX_LOG_LINES = 120;

const el = {
    connection: document.getElementById('connection'),
    philosophers: document.getElementById('philosophers-body'),
    alerts: document.getElementById('alerts'),
    log: document.getElementById('log'),
    footer: document.getElementById('footer-info'),
    statPhilosophers: document.getElementById('stat-philosophers'),
    statEvents: document.getElementById('stat-events'),
    statMeals: document.getElementById('stat-meals'),
    statWaiting: document.getElementById('stat-waiting'),
    statDenials: document.getElementById('stat-denials'),
    statConflicts: document.getElementById('stat-conflicts')
};

function formatMs(value) {
    if (value === null || value === undefined) {
        return '-';
    }
    return Math.round(value).toString();
}

function renderSnapshot(snapshot) {
    el.statPhilosophers.textContent = snapshot.philosopherCount;
    el.statEvents.textContent = snapshot.totalEvents;
    el.statMeals.textContent = snapshot.totalMeals;
    el.statWaiting.textContent = snapshot.waiting;
    el.statDenials.textContent = snapshot.totalDenials;
    el.statConflicts.textContent = snapshot.forkConflicts.length;

    el.philosophers.innerHTML = snapshot.philosophers.map((p) => `
        <tr>
            <td>${p.philosopherId}</td>
            <td><span class="state state-${p.state}">${p.state}</span></td>
            <td>${p.meals}</td>
            <td>${p.forksHeld.length ? p.forksHeld.join(', ') : '-'}</td>
            <td>${formatMs(p.waitingSinceMs)}</td>
            <td>${formatMs(p.averageWaitMs)}</td>
            <td>${p.lamportClock}</td>
        </tr>`).join('');

    const alerts = [];
    snapshot.starved.forEach((id) => alerts.push(`Famine suspectee : ${id} attend depuis trop longtemps`));
    snapshot.forkConflicts.forEach((c) => alerts.push(
        `Violation d'exclusion mutuelle : fourchette ${c.forkId} detenue par ${c.firstHolder} puis ${c.secondHolder}`));

    el.alerts.innerHTML = alerts.length
        ? alerts.map((a) => `<li class="alert">${a}</li>`).join('')
        : '<li class="muted">Aucune alerte</li>';

    el.footer.textContent = `monitor-service - instantane du ${new Date(snapshot.generatedAt).toLocaleTimeString()}`;
}

async function refresh() {
    try {
        const response = await fetch('/api/dashboard');
        if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
        }
        renderSnapshot(await response.json());
    } catch (error) {
        el.footer.textContent = `Erreur de rafraichissement : ${error.message}`;
    }
}

function appendLog(event) {
    const line = document.createElement('li');
    const forks = event.forks && event.forks.length ? ` fourchettes=[${event.forks.join(',')}]` : '';
    const details = event.details ? ` ${event.details}` : '';
    line.innerHTML = `<span class="clock">L${event.lamportClock}</span>`
        + `<span class="type">${event.type}</span>`
        + `${event.philosopherId}${forks}${details}`;
    el.log.prepend(line);
    while (el.log.childElementCount > MAX_LOG_LINES) {
        el.log.removeChild(el.log.lastChild);
    }
}

function connect() {
    const source = new EventSource('/api/events/stream');

    source.addEventListener('connected', () => {
        el.connection.textContent = 'connecte';
        el.connection.className = 'badge badge-ok';
    });

    source.addEventListener('event', (message) => {
        appendLog(JSON.parse(message.data));
    });

    source.onerror = () => {
        el.connection.textContent = 'reconnexion...';
        el.connection.className = 'badge badge-warn';
    };
}

connect();
refresh();
setInterval(refresh, 2000);
