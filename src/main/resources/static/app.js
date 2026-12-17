const $ = (id) => document.getElementById(id);
const money = new Intl.NumberFormat(undefined, { style: 'currency', currency: 'USD' });

function cell(text, className) {
  const td = document.createElement('td');
  td.textContent = text;
  if (className) td.className = className;
  return td;
}

async function loadProducts() {
  const res = await fetch('/api/v1/products', { cache: 'no-store' });
  const products = await res.json();
  const body = $('products');
  body.replaceChildren();
  if (products.length === 0) {
    const tr = document.createElement('tr');
    const td = cell('No products yet.', 'muted');
    td.colSpan = 5;
    tr.append(td);
    body.append(tr);
    return;
  }
  for (const p of products) {
    const tr = document.createElement('tr');
    const actions = document.createElement('td');
    const del = document.createElement('button');
    del.textContent = 'Delete';
    del.className = 'link';
    del.addEventListener('click', async () => {
      await fetch(`/api/v1/products/${p.id}`, { method: 'DELETE' });
      loadProducts();
    });
    actions.append(del);
    tr.append(
      cell(p.sku, 'mono'),
      cell(p.name),
      cell(money.format(p.price), 'num'),
      cell(String(p.stock), 'num'),
      actions,
    );
    body.append(tr);
  }
}

async function loadRelease() {
  try {
    const res = await fetch('/actuator/info', { cache: 'no-store' });
    const info = await res.json();
    $('version').textContent = `version ${info.app?.version ?? '?'}`;
    $('commit').textContent = `commit ${(info.app?.commit ?? '').slice(0, 12)}`;
    $('status').className = 'dot ok';
    $('status').title = 'live';
  } catch {
    $('status').className = 'dot bad';
    $('status').title = 'unreachable';
  }
}

$('add-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = event.currentTarget;
  const data = Object.fromEntries(new FormData(form));
  $('form-error').textContent = '';
  const res = await fetch('/api/v1/products', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      sku: data.sku.trim().toUpperCase(),
      name: data.name.trim(),
      price: Number(data.price),
      stock: Number(data.stock),
    }),
  });
  if (res.ok) {
    form.reset();
    loadProducts();
    return;
  }
  const problem = await res.json().catch(() => ({}));
  const fields = problem.errors
    ? Object.entries(problem.errors).map(([field, msg]) => `${field} ${msg}`).join(', ')
    : '';
  $('form-error').textContent = fields || problem.detail || `Request failed (${res.status})`;
});

loadProducts();
loadRelease();
setInterval(loadRelease, 10_000);
