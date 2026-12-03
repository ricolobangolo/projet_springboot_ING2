/**
 * Tableau de bord du moniteur.
 *
 * Deux sources de donnees :
 *  - GET /api/dashboard : instantane consolide, rafraichi periodiquement ;
 *  - GET /api/events/stream (SSE) : flux d'evenements pousse par le moniteur.
 */
const MAX_LOG_LINES = 120;
let refreshInFlight = false;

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

function addCell(row, value) {
    const cell = document.createElement('td');
    cell.textContent = value === null || value === undefined ? '-' : String(value);
    row.append(cell);
    return cell;
}

function renderSnapshot(snapshot) {
    el.statPhilosophers.textContent = snapshot.philosopherCount;
    el.statEvents.textContent = snapshot.totalEvents;
    el.statMeals.textContent = snapshot.totalMeals;
    el.statWaiting.textContent = snapshot.waiting;
    el.statDenials.textContent = snapshot.totalDenials;
    el.statConflicts.textContent = snapshot.forkConflicts.length;

    const rows = snapshot.philosophers.map((p) => {
        const row = document.createElement('tr');
        addCell(row, p.philosopherId);

        const stateCell = addCell(row, '');
        const state = document.createElement('span');
        const knownStates = ['THINKING', 'HUNGRY', 'EATING'];
        const stateName = knownStates.includes(p.state) ? p.state : 'UNKNOWN';
        state.className = `state state-${stateName}`;
        state.textContent = p.state === null || p.state === undefined ? '-' : String(p.state);
        stateCell.append(state);

        addCell(row, p.meals);
        addCell(row, p.forksHeld.length ? p.forksHeld.join(', ') : '-');
        addCell(row, formatMs(p.waitingSinceMs));
        addCell(row, formatMs(p.averageWaitMs));
        addCell(row, p.lamportClock);
        return row;
    });
    el.philosophers.replaceChildren(...rows);

    const alerts = [];
    snapshot.starved.forEach((id) => alerts.push(`Famine suspectee : ${id} attend depuis trop longtemps`));
    snapshot.forkConflicts.forEach((c) => alerts.push(
        `Violation d'exclusion mutuelle : fourchette ${c.forkId} detenue par ${c.firstHolder} puis ${c.secondHolder}`));

    const alertElements = alerts.map((message) => {
        const item = document.createElement('li');
        item.className = 'alert';
        item.textContent = message;
        return item;
    });
    if (alertElements.length === 0) {
        const item = document.createElement('li');
        item.className = 'muted';
        item.textContent = 'Aucune alerte';
        alertElements.push(item);
    }
    el.alerts.replaceChildren(...alertElements);

    el.footer.textContent = `monitor-service - instantane du ${new Date(snapshot.generatedAt).toLocaleTimeString()}`;
}

async function refresh() {
    if (refreshInFlight) {
        return;
    }
    refreshInFlight = true;
    try {
        const response = await fetch('/api/dashboard');
        if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
        }
        renderSnapshot(await response.json());
    } catch (error) {
        el.footer.textContent = `Erreur de rafraichissement : ${error.message}`;
    } finally {
        refreshInFlight = false;
    }
}

function appendLog(event) {
    const line = document.createElement('li');
    const forks = event.forks && event.forks.length ? ` fourchettes=[${event.forks.join(',')}]` : '';
    const details = event.details ? ` ${event.details}` : '';
    const clock = document.createElement('span');
    clock.className = 'clock';
    clock.textContent = `L${event.lamportClock}`;

    const type = document.createElement('span');
    type.className = 'type';
    type.textContent = event.type === null || event.type === undefined ? '-' : String(event.type);

    const message = document.createTextNode(
        `${event.philosopherId === null || event.philosopherId === undefined ? '-' : event.philosopherId}${forks}${details}`);
    line.replaceChildren(clock, type, message);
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
