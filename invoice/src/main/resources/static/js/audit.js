/*
 * Audit log page (audit/list.html): the rows, the details of a row and the statistics come from the JSON API
 * given by data-api on the filter form. Loaded by that page only.
 */
(() => {
  const form = document.getElementById('filters'), rows = document.getElementById('rows');
  const api = form.dataset.api;
  const previous = document.getElementById('previous'), next = document.getElementById('next');
  let current = 0, last;
  // The audit stores the time in UTC: the date is taken in local time, shown like the other dates of the app (yyyy-MM-dd).
  const formatDate = value => {
    if (!value) return '';
    const text = String(value), date = new Date(/[zZ]|[+-]\d\d:\d\d$/.test(text) ? text : text + 'Z');
    if (isNaN(date)) return text;
    const pad = number => String(number).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
  };
  const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  // Modules are stored with their technical names; they are shown with the names used on the screens.
  const MODULE_LABELS = {AppUser: 'User', PaymentDetails: 'GP invoice link', PaymentHistory: 'Payment history', GpInvoice: 'GP invoice'};
  const moduleLabel = code => MODULE_LABELS[code] || code;
  document.querySelectorAll('#entity option').forEach(option => { if (option.value) option.textContent = moduleLabel(option.value); });
  async function load(page = 0) {
    current = page; const params = new URLSearchParams(new FormData(form)); params.set('page', page);
    [...params].forEach(([key, value]) => { if (!value) params.delete(key); });
    try {
      const response = await fetch(api + '?' + params); if (!response.ok) throw new Error(response.statusText);
      // New rows come in the order of the server: no column is shown as sorted any more.
      document.querySelectorAll('.audit-table th[aria-sort]').forEach(th => th.removeAttribute('aria-sort'));
      last = await response.json(); rows.innerHTML = last.content.length ? last.content.map(item =>
        `<tr data-id="${item.id}"><td class="audit-toggle-cell"><button type="button" class="btn-detail" title="View details" aria-label="View details"><i class="bi bi-plus-lg"></i></button></td><td class="text-nowrap">${escapeHtml(formatDate(item.timestamp))}</td><td>${escapeHtml(item.username || 'Anonymous')}</td><td>${escapeHtml(item.ipAddress)}</td><td><span class="status-badge">${escapeHtml(item.action)}</span></td><td>${escapeHtml(moduleLabel(item.entityName))}</td><td>${escapeHtml(item.entityId)}</td><td>${escapeHtml(item.description)}</td><td><span class="status-badge" data-status="${escapeHtml(item.status)}">${escapeHtml(item.status)}</span></td></tr>`).join('') : '<tr><td colspan="9" class="empty-state">No audit logs match your filters.</td></tr>';
      // Footer: same texts as the server-side pager.
      const first = last.number * last.size + 1;
      document.getElementById('total').textContent = last.totalElements.toLocaleString('en-US');
      document.getElementById('footer').classList.toggle('d-none', last.totalElements === 0);
      document.getElementById('range').textContent = `Showing ${first}-${first + last.numberOfElements - 1} of ${last.totalElements.toLocaleString('en-US')}`;
      document.getElementById('page').textContent = `Page ${last.number + 1} of ${Math.max(last.totalPages, 1)}`;
      previous.classList.toggle('disabled', last.first); next.classList.toggle('disabled', last.last);
    } catch (error) { document.getElementById('error').textContent = 'The audit logs could not be loaded: the server did not answer. Reload the page and try again.'; document.getElementById('error').classList.remove('d-none'); }
  }
  form.addEventListener('submit', event => { event.preventDefault(); load(0); });
  // The + button of a row opens its details right under it (any number can stay open); the - button closes them.
  const setToggle = (button, open) => {
    button.title = open ? 'Hide details' : 'View details'; button.setAttribute('aria-label', button.title);
    button.querySelector('i').className = open ? 'bi bi-dash-lg' : 'bi bi-plus-lg';
  };
  rows.addEventListener('click', async event => {
    const button = event.target.closest('.btn-detail'); if (!button) return;
    const row = button.closest('tr[data-id]');
    if (row.classList.contains('is-selected')) {
      row.classList.remove('is-selected'); setToggle(button, false);
      if (row.nextElementSibling?.classList.contains('audit-detail-row')) row.nextElementSibling.remove();
      return;
    }
    row.classList.add('is-selected'); setToggle(button, true);
    const response = await fetch(api + '/' + row.dataset.id);
    if (!response.ok) { row.classList.remove('is-selected'); setToggle(button, false); return; }
    // Closed again (or the list reloaded) while the details were loading: nothing to show.
    if (!row.isConnected || !row.classList.contains('is-selected')) return;
    const item = await response.json();
    const detail = document.createElement('tr'); detail.className = 'audit-detail-row';
    detail.innerHTML = `<td colspan="9" class="audit-details-body"><p class="audit-summary"></p><pre class="audit-values"></pre></td>`;
    detail.querySelector('.audit-summary').textContent = `${item.description} | ${item.username || 'Anonymous'} | ${formatDate(item.timestamp)} | ${item.ipAddress || ''} | ${item.userAgent || ''}`;
    detail.querySelector('.audit-values').textContent = JSON.stringify({oldValues: item.oldValues ? JSON.parse(item.oldValues) : null, newValues: item.newValues ? JSON.parse(item.newValues) : null, additionalData: item.additionalData ? JSON.parse(item.additionalData) : null}, null, 2);
    row.after(detail);
  });
  previous.onclick = () => { if (last && !last.first) load(current - 1); };
  next.onclick = () => { if (last && !last.last) load(current + 1); };
  fetch(api + '/statistics').then(response => response.json()).then(data => document.getElementById('statistics').textContent = `Success: ${data.successful.toLocaleString('en-US')} | Failed: ${data.failed.toLocaleString('en-US')} | Today: ${data.today.toLocaleString('en-US')}`);
  load();
})();
