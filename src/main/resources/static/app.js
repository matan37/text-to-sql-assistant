const $ = (id) => document.getElementById(id);

const examples = [
  'Her kategoride kaç ürün var?',
  'Which 5 users spent the most?',
  'Show the number of orders per month',
];

function element(tag, text, className) {
  const node = document.createElement(tag);
  // textContent, never innerHTML: results and SQL are untrusted text.
  if (text !== undefined) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function renderTable(columns, rows) {
  const head = element('tr');
  columns.forEach((name, i) => {
    const numeric = rows.some((row) => typeof row[i] === 'number');
    head.append(element('th', name, numeric ? 'number' : ''));
  });
  const thead = element('thead');
  thead.append(head);

  const tbody = element('tbody');
  rows.forEach((row) => {
    const tr = element('tr');
    row.forEach((value) => {
      if (value === null) tr.append(element('td', 'NULL', 'null'));
      else if (typeof value === 'number') tr.append(element('td', value.toLocaleString('en-US'), 'number'));
      else tr.append(element('td', String(value)));
    });
    tbody.append(tr);
  });
  $('table').replaceChildren(thead, tbody);
}

function renderResult(data) {
  if (data.refused) {
    setStatus(data.error, 'refused');
    return;
  }
  $('sql').textContent = data.sql;

  const failed = data.attempts.filter((attempt) => attempt.error);
  $('failures').hidden = failed.length === 0;
  $('failures').querySelector('summary').textContent = `Failed attempts (${failed.length})`;
  $('failures').querySelector('ol').replaceChildren(...failed.map((attempt) => {
    const item = element('li');
    item.append(element('pre', attempt.sql), element('p', attempt.error, 'error'));
    return item;
  }));

  renderTable(data.columns, data.rows);
  $('result').hidden = false;

  const seconds = (data.durationMs / 1000).toFixed(1);
  if (data.success) {
    const more = data.truncated ? ' (row limit reached)' : '';
    const unit = data.rows.length === 1 ? 'row' : 'rows';
    setStatus(`${data.rows.length} ${unit}${more}, attempt ${data.attempts.length}, ${seconds} s`);
  } else {
    setStatus(`Could not produce a working query (${data.attempts.length} attempts): ${data.error}`, 'error');
  }
}

function setStatus(text, className = '') {
  $('status').textContent = text;
  $('status').className = className;
}

async function ask(question) {
  $('submit').disabled = true;
  $('result').hidden = true;
  setStatus('Writing the query… This can take a while on a local model.');
  try {
    const response = await fetch('/api/ask', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ question }),
    });
    const data = await response.json();
    if (response.ok) renderResult(data);
    else setStatus(data.error || 'Something went wrong.', 'error');
  } catch {
    setStatus('Could not reach the server.', 'error');
  } finally {
    $('submit').disabled = false;
  }
}

$('form').addEventListener('submit', (event) => {
  event.preventDefault();
  const question = $('question').value.trim();
  if (question) ask(question);
});

examples.forEach((text) => {
  const button = element('button', text);
  button.type = 'button';
  button.addEventListener('click', () => {
    $('question').value = text;
    $('form').requestSubmit();
  });
  $('examples').append(button);
});

fetch('/api/schema')
  .then((response) => response.json())
  .then((data) => {
    $('schema').textContent = data.schema;
    $('model').textContent = `Model: ${data.model}`;
  })
  .catch(() => { $('schema').textContent = 'Could not load the schema.'; });
