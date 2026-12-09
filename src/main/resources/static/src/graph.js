const nodeHeight = 66;
const rowHeight = 100;
// Обход в ширину размещает узлы по числу переходов от начального состояния.
function columnsFor(schema) {
    const statesById = new Map(schema.states.map(state => [state.id, state]));
    const visited = new Set([schema.initial]);
    const columns = [[stateById(schema.initial)]];
    for (let index = 0; index < columns.length; index++) {
        const next = [];
        for (const state of columns[index]) {
            for (const { target } of state.transitions) {
                if (visited.has(target))
                    continue;
                visited.add(target);
                next.push(stateById(target));
            }
        }
        if (next.length)
            columns.push(next);
    }
    const unreachable = schema.states.filter(state => !visited.has(state.id));
    if (unreachable.length)
        columns.push(unreachable);
    return columns;
    function stateById(id) {
        const state = statesById.get(id);
        if (!state)
            throw new Error(`Не удалось разместить состояние «${id}».`);
        return state;
    }
}
// Четыре точки кривой Безье задают стрелку, обратный переход или петлю.
function edgePoints(from, to, nodeWidth) {
    const half = nodeWidth / 2;
    if (from === to) {
        return [
            { x: from.x + 16, y: from.y - nodeHeight / 2 },
            { x: from.x + 27, y: from.y - 91 },
            { x: from.x + half + 49, y: from.y - 53 },
            { x: from.x + half, y: from.y - 12 },
        ];
    }
    if (from.x === to.x) {
        return [
            { x: from.x + half, y: from.y + 12 },
            { x: from.x + half + 45, y: from.y + 12 },
            { x: to.x + half + 45, y: to.y - 12 },
            { x: to.x + half, y: to.y - 12 },
        ];
    }
    const forward = from.x < to.x;
    const x1 = from.x + (forward ? half : -half);
    const x2 = to.x + (forward ? -half : half);
    const offset = forward ? 0 : 23;
    const bend = (x2 - x1) * 0.44;
    const arc = forward ? 0 : Math.max(48, Math.abs(x2 - x1) * 0.27);
    return [
        { x: x1, y: from.y + offset },
        { x: x1 + bend, y: from.y + offset + arc },
        { x: x2 - bend, y: to.y + offset + arc },
        { x: x2, y: to.y + offset },
    ];
}
function drawEdge(context, edge) {
    const { points: [start, first, second, end], active } = edge;
    const color = active ? '#333333' : '#777777';
    context.strokeStyle = color;
    context.fillStyle = color;
    context.lineWidth = active ? 2 : 1.35;
    context.beginPath();
    context.moveTo(start.x, start.y);
    context.bezierCurveTo(first.x, first.y, second.x, second.y, end.x, end.y);
    context.stroke();
    const angle = Math.atan2(end.y - second.y, end.x - second.x);
    const size = 7;
    context.beginPath();
    context.moveTo(end.x, end.y);
    context.lineTo(end.x - size * Math.cos(angle - 0.48), end.y - size * Math.sin(angle - 0.48));
    context.lineTo(end.x - size * Math.cos(angle + 0.48), end.y - size * Math.sin(angle + 0.48));
    context.closePath();
    context.fill();
}
function drawLabel(context, { points, event, active, index }) {
    const [start, first, second, end] = points;
    const x = (start.x + 3 * first.x + 3 * second.x + end.x) / 8;
    const y = (start.y + 3 * first.y + 3 * second.y + end.y) / 8 - 9 - index * 15;
    const caption = event.length > 15 ? `${event.slice(0, 14)}…` : event;
    context.font = '12px Consolas, monospace';
    context.textAlign = 'center';
    context.textBaseline = 'middle';
    const width = context.measureText(caption).width + 10;
    context.fillStyle = '#f5f5f5';
    context.fillRect(x - width / 2, y - 8, width, 16);
    context.fillStyle = active ? '#222222' : '#555555';
    context.fillText(caption, x, y);
}
export class StateGraph {
    viewport;
    surface;
    canvas;
    nodes;
    #model;
    constructor(viewport, surface, canvas, nodes) {
        this.viewport = viewport;
        this.surface = surface;
        this.canvas = canvas;
        this.nodes = nodes;
        new ResizeObserver(() => this.#draw()).observe(viewport);
    }
    render(schema, current) {
        this.#model = { schema, current };
        this.#draw();
    }
    #draw() {
        const viewportWidth = this.viewport.clientWidth;
        if (!this.#model || !viewportWidth)
            return;
        const { schema, current: { id: current, transitions } } = this.#model;
        const next = new Set(transitions.map(transition => transition.target));
        const columns = columnsFor(schema);
        const nodeWidth = viewportWidth < 600 ? 124 : 136;
        const minimumWidth = columns.length * nodeWidth + (columns.length - 1) * 46 + 56;
        const width = Math.max(viewportWidth, minimumWidth);
        const rows = Math.max(...columns.map(column => column.length));
        const height = Math.max(390, rows * rowHeight + 66);
        const positions = new Map();
        const extraMargin = Math.min(32, (width - minimumWidth) / 5);
        const columnStep = (width - nodeWidth - 56 - 2 * extraMargin) / Math.max(1, columns.length - 1);
        for (const [columnIndex, column] of columns.entries()) {
            const x = columns.length === 1 ? width / 2 : nodeWidth / 2 + 19 + extraMargin + columnIndex * columnStep;
            const centerY = height / 2;
            for (const [rowIndex, state] of column.entries()) {
                positions.set(state.id, { x, y: centerY + (rowIndex - (column.length - 1) / 2) * rowHeight });
            }
        }
        this.surface.style.width = `${width}px`;
        this.surface.style.height = `${height}px`;
        this.surface.style.setProperty('--node-width', `${nodeWidth}px`);
        const scale = Math.min(window.devicePixelRatio || 1, 2, 4096 / Math.max(width, height));
        this.canvas.width = Math.round(width * scale);
        this.canvas.height = Math.round(height * scale);
        const context = this.canvas.getContext('2d');
        if (context) {
            context.setTransform(scale, 0, 0, scale, 0, 0);
            const edges = [];
            for (const state of schema.states) {
                const counts = new Map();
                for (const { target, event } of state.transitions) {
                    const index = counts.get(target) ?? 0;
                    counts.set(target, index + 1);
                    const points = edgePoints(positionOf(state.id), positionOf(target), nodeWidth);
                    edges.push({ points, event, active: state.id === current, index });
                }
            }
            edges.sort((left, right) => Number(left.active) - Number(right.active));
            for (const edge of edges)
                drawEdge(context, edge);
            for (const edge of edges)
                drawLabel(context, edge);
        }
        // HTML-узлы доступны для чтения, даже если Canvas недоступен.
        const fragment = document.createDocumentFragment();
        for (const state of schema.states) {
            const { x, y } = positionOf(state.id);
            const node = document.createElement('div');
            node.className = 'graph-node';
            node.dataset.status = state.id === current ? 'current' : next.has(state.id) ? 'next' : 'other';
            node.style.left = `${x}px`;
            node.style.top = `${y}px`;
            node.setAttribute('role', 'listitem');
            if (state.id === current)
                node.setAttribute('aria-current', 'step');
            const caption = document.createElement('strong');
            caption.textContent = state.label;
            const id = document.createElement('code');
            id.textContent = state.id;
            const detail = document.createElement('span');
            detail.className = 'sr-only';
            detail.textContent = state.transitions.length
                ? state.transitions.map(({ event, target }) => `${event} → ${target}`).join(', ')
                : 'Нет исходящих событий';
            node.title = `${state.label} (${state.id}) · ${detail.textContent}`;
            node.append(caption, id, detail);
            fragment.append(node);
        }
        this.nodes.replaceChildren(fragment);
        function positionOf(id) {
            const position = positions.get(id);
            if (!position)
                throw new Error(`Координаты узла «${id}» отсутствуют.`);
            return position;
        }
    }
}
//# sourceMappingURL=graph.js.map