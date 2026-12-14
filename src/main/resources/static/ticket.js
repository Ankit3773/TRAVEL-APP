// Find my ticket / Cancel ticket: POST /api/tickets/lookup and /api/tickets/cancel with
// { pnr, phone }. No login. The server answers the same 404 for a wrong PNR and a wrong phone.
(function () {
  const API_BASE_URL = (window.NARAYAN_TRAVELS_CONFIG?.apiBaseUrl || '').replace(/\/$/, '');
  const form = document.getElementById('ticket-form');
  const pnrInput = document.getElementById('ticket-pnr');
  const phoneInput = document.getElementById('ticket-phone');
  const findBtn = document.getElementById('ticket-find-btn');
  const statusEl = document.getElementById('ticket-status');
  const resultEl = document.getElementById('ticket-result');
  const cardEl = document.getElementById('ticket-card');
  const cancelBtn = document.getElementById('ticket-cancel-btn');
  const confirmEl = document.getElementById('ticket-confirm');
  const confirmText = document.getElementById('ticket-confirm-text');
  const confirmBtn = document.getElementById('ticket-confirm-btn');
  const keepBtn = document.getElementById('ticket-keep-btn');

  // The values of the last successful lookup; cancel sends exactly these.
  let current = null;

  const BUS_TYPES = { AC: 'AC Seater', NON_AC: 'Non-AC Seater', SLEEPER: 'Sleeper', SEATER: 'Seater' };
  const GENDERS = { FEMALE: 'Female', MALE: 'Male', OTHER: 'Other' };

  function e(value) {
    return String(value ?? '').replace(/[&<>"']/g, ch => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[ch]));
  }

  function setStatus(message, kind) {
    statusEl.textContent = message || '';
    statusEl.className = 'summary' + (kind ? ` status-${kind}` : '');
  }

  function normalizePnr(raw) {
    return String(raw || '').replace(/\s/g, '').toUpperCase();
  }

  // Same rule as the server: strip +91 / 0 and separators, then 10 digits starting 6-9.
  function normalizePhone(raw) {
    const value = String(raw || '').trim();
    if (!value || !/^[+\d\s().-]+$/.test(value)) return null;
    let digits = value.replace(/\D/g, '');
    if (digits.length === 12 && digits.startsWith('91')) digits = digits.slice(2);
    else if (digits.length === 11 && digits.startsWith('0')) digits = digits.slice(1);
    return /^[6-9]\d{9}$/.test(digits) ? digits : null;
  }

  function formatDate(iso) {
    if (!iso) return '-';
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(y, m - 1, d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
  }

  function formatTime(value) {
    return value ? String(value).slice(0, 5) : '-';
  }

  // Keeps paise when there are any: 75% of ₹330 is ₹247.50.
  // "Patna Junction, 08:15 (Sample stop - Mahavir Mandir side)"; marks a drop on the next day.
  function stopText(stop, travelDate) {
    if (!stop) return '';
    const time = stop.time ? stop.time.slice(11, 16) : '';
    const nextDay = stop.time && travelDate && stop.time.slice(0, 10) !== travelDate ? ' (next day)' : '';
    return `${stop.name}${time ? `, ${time}${nextDay}` : ''}${stop.landmark ? ` (${stop.landmark})` : ''}`;
  }

  function formatAmount(amount) {
    const value = Number(amount || 0);
    const digits = Number.isInteger(value) ? 0 : 2;
    return `₹${value.toLocaleString('en-IN', { minimumFractionDigits: digits, maximumFractionDigits: digits })}`;
  }

  function paymentLabel(ticket) {
    if (ticket.paymentMode === 'PAY_ON_BOARD') return 'Pay on board';
    return ticket.paymentStatus === 'PAID' ? 'Paid online' : 'Payment pending';
  }

  async function post(path, body) {
    const res = await fetch(`${API_BASE_URL}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    });
    const isJson = res.headers.get('content-type')?.includes('application/json');
    const data = isJson ? await res.json() : null;
    if (!res.ok) {
      const err = new Error(data?.error || 'Something went wrong. Please try again.');
      err.status = res.status;
      throw err;
    }
    return data;
  }

  function render(ticket) {
    const cancelled = ticket.bookingStatus === 'CANCELLED';
    const passengers = (ticket.passengers || []).map(p => {
      const details = [p.age, GENDERS[p.gender]].filter(Boolean).join(', ');
      return `Seat ${e(p.seatNumber)}: ${e(p.name)}${details ? ` (${e(details)})` : ''}`;
    }).join('<br>');
    cardEl.innerHTML = `
      <div class="confirmation-row"><span>PNR</span><strong class="pnr-value">${e(ticket.pnr)}</strong></div>
      <div class="confirmation-row"><span>Status</span><strong class="${cancelled ? 'ticket-cancelled' : ''}">${cancelled ? 'Cancelled' : 'Booked'}</strong></div>
      <div class="confirmation-row"><span>Route</span><strong>${e(ticket.source)} → ${e(ticket.destination)}</strong></div>
      <div class="confirmation-row"><span>Travel</span><strong>${formatDate(ticket.travelDate)} | ${formatTime(ticket.departureTime)}</strong></div>
      <div class="confirmation-row"><span>Boarding</span><strong>${e(stopText(ticket.boardingStop, ticket.travelDate) || ticket.boardingPoint || '-')}</strong></div>
      ${ticket.droppingStop ? `<div class="confirmation-row"><span>Dropping</span><strong>${e(stopText(ticket.droppingStop, ticket.travelDate))}</strong></div>` : ''}
      <div class="confirmation-row"><span>Bus</span><strong>${e(BUS_TYPES[ticket.busType] || ticket.busType || '-')}</strong></div>
      <div class="confirmation-row"><span>Passengers</span><strong>${passengers || '-'}</strong></div>
      <div class="confirmation-row"><span>Payment</span><strong>${e(paymentLabel(ticket))}</strong></div>
      <div class="confirmation-row"><span>Amount</span><strong>${formatAmount(ticket.amount)}</strong></div>
      ${ticket.refundAmount != null
        ? `<div class="confirmation-row"><span>Refund</span><strong>${formatAmount(ticket.refundAmount)} (${e(ticket.refundPercent)}%)</strong></div>`
        : ''}
    `;
    confirmEl.classList.add('hidden');
    cancelBtn.classList.toggle('hidden', !ticket.cancellable);
    resultEl.classList.remove('hidden');
  }

  form.addEventListener('submit', async event => {
    event.preventDefault();
    const pnr = normalizePnr(pnrInput.value);
    const phone = normalizePhone(phoneInput.value);
    if (!/^NT[A-Z0-9]{8}$/.test(pnr)) {
      setStatus('Enter the 10-character PNR from your confirmation, starting with NT.', 'err');
      pnrInput.focus();
      return;
    }
    if (!phone) {
      setStatus('Enter a valid 10-digit Indian mobile number.', 'err');
      phoneInput.focus();
      return;
    }
    findBtn.disabled = true;
    setStatus('Looking up your ticket...');
    resultEl.classList.add('hidden');
    current = null;
    try {
      const ticket = await post('/api/tickets/lookup', { pnr, phone });
      current = { pnr, phone };
      setStatus('');
      render(ticket);
    } catch (err) {
      setStatus(err.message, 'err');
    } finally {
      findBtn.disabled = false;
    }
  });

  // Step 1: ask the server what cancelling now would refund (changes nothing), and show it.
  cancelBtn.addEventListener('click', async () => {
    if (!current) return;
    cancelBtn.disabled = true;
    try {
      const quote = await post('/api/tickets/refund-quote', current);
      confirmText.textContent = Number(quote.amountPaid) > 0
        ? `You will get ${formatAmount(quote.refundAmount)} back (${quote.refundPercent}% of ${formatAmount(quote.amountPaid)}). Cancel ticket ${current.pnr}? This cannot be undone.`
        : `Nothing was paid online, so there is no refund. Cancel ticket ${current.pnr}? This cannot be undone.`;
      confirmEl.classList.remove('hidden');
      cancelBtn.classList.add('hidden');
      setStatus('');
    } catch (err) {
      setStatus(err.message, 'err');
    } finally {
      cancelBtn.disabled = false;
    }
  });

  keepBtn.addEventListener('click', () => {
    confirmEl.classList.add('hidden');
    cancelBtn.classList.remove('hidden');
  });

  // Step 2: cancel. The server works the refund out again at this moment, which is what is stored.
  confirmBtn.addEventListener('click', async () => {
    if (!current) return;
    confirmBtn.disabled = true;
    try {
      const ticket = await post('/api/tickets/cancel', current);
      render(ticket);
      setStatus(`Your ticket is cancelled and the seat released. Refund: ${formatAmount(ticket.refundAmount)}.`, 'ok');
    } catch (err) {
      setStatus(err.message, 'err');
    } finally {
      confirmBtn.disabled = false;
    }
  });

  // /ticket.html?pnr=NT... fills the PNR (the phone is never put in a URL).
  const pnrFromUrl = new URLSearchParams(window.location.search).get('pnr');
  if (pnrFromUrl) pnrInput.value = normalizePnr(pnrFromUrl).slice(0, 12);
})();
