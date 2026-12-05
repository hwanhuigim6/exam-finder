// 틈새시험 — 화면의 버튼이 우리 REST API를 부르는 코드.
// 화면을 JavaScript로 다시 그리지 않는다. 성공하면 서버가 그린 화면(JSP)을 다시 읽는다 (PLAN.md 3.3).

'use strict';

document.addEventListener('DOMContentLoaded', () => {
  setUpPeriodForm(document.querySelector('[data-period-form]'));
  setUpCertSearch(document.querySelector('[data-cert-search]'));
  setUpGoalList(document.querySelector('[data-goal-list]'));
  setUpCertSchedule(document.querySelector('[data-cert-schedule]'));
  setUpHomeRefresh(document.querySelector('[data-home-refresh]'));
});

/** 비는 기간 추가: POST /api/periods → 201이면 ?added=새 ID 로 화면을 다시 읽는다. */
function setUpPeriodForm(form) {
  if (!form) {
    return;
  }
  const start = form.elements.namedItem('startDate');
  const end = form.elements.namedItem('endDate');
  const errorBox = form.querySelector('[data-form-error]');
  const button = form.querySelector('[data-submit]');

  // 끝나는 날은 시작하는 날보다 앞을 고를 수 없게 한다. 서버도 같은 검사를 한다.
  start.addEventListener('change', () => {
    end.min = start.value || start.min;
    if (end.value && start.value && end.value < start.value) {
      end.value = start.value;
    }
  });

  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    hideError(errorBox);
    if (!form.checkValidity()) {
      showError(errorBox, firstInvalidMessage(form));
      return;
    }
    setBusy(button, true, '저장하는 중…');
    try {
      const response = await fetch(form.dataset.api, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({
          name: form.elements.namedItem('name').value,
          startDate: start.value,
          endDate: end.value,
        }),
      });
      const data = await response.json().catch(() => null);
      if (response.status === 201 && data) {
        window.location.replace(window.location.pathname + '?added=' + encodeURIComponent(data.id));
        return;
      }
      showError(errorBox, data?.error?.message ?? `저장하지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
  });
}

/** 브라우저 기본 말풍선 대신 우리 문장으로 알려 준다 (휴대폰에서 말풍선이 가려지는 경우가 있어서). */
function firstInvalidMessage(form) {
  const field = form.querySelector(':invalid');
  if (!field) {
    return '입력을 확인해 주세요.';
  }
  field.focus();
  if (field.name === 'name') {
    return '기간 이름을 적어 주세요. 예: 겨울방학';
  }
  if (field.validity.rangeUnderflow) {
    // 시작하는 날의 최소값은 오늘이다. 끝나는 날의 최소값이 오늘보다 뒤라면 시작하는 날 때문이다.
    const today = form.elements.namedItem('startDate').min;
    return field.min === today
      ? '이미 지난 날짜는 고를 수 없습니다.'
      : '끝나는 날은 시작하는 날과 같거나 뒤여야 합니다.';
  }
  return field.name === 'startDate' ? '시작하는 날을 골라 주세요.' : '끝나는 날을 골라 주세요.';
}

/** 버튼을 잠그고 돌아가는 표시와 busyLabel을 보여 준다. 풀면 원래 글자로 돌린다. */
function setBusy(button, busy, busyLabel) {
  const label = button.querySelector('[data-label]');
  if (busy) {
    button.dataset.idleLabel = label.textContent;
    label.textContent = busyLabel;
  } else if (button.dataset.idleLabel) {
    label.textContent = button.dataset.idleLabel;
  }
  button.disabled = busy;
  button.querySelector('[data-spinner]').classList.toggle('d-none', !busy);
}

/**
 * 자격증 찾기: GET /api/certs?q= 의 결과를 template으로 그린다.
 * 담기: POST /api/goals → 201이면 그 자격증의 일정을 받아 두고, ?q=검색어&added=종목코드 로 화면을 다시 읽는다.
 * 주소에 q가 있으면(담은 뒤 다시 읽었을 때) 바로 같은 검색을 한다.
 */
function setUpCertSearch(form) {
  if (!form) {
    return;
  }
  const input = form.elements.namedItem('q');
  const searchButton = form.querySelector('button[type="submit"]');
  const list = document.querySelector('[data-cert-results]');
  const template = document.getElementById('cert-hit-template');
  const spinner = document.querySelector('[data-search-spinner]');
  const message = document.querySelector('[data-search-message]');
  const errorBox = document.querySelector('[data-search-error]');
  const empty = document.querySelector('[data-search-empty]');
  const emptyText = document.querySelector('[data-search-empty-text]');
  let lastQuery = '';
  // 빨리 두 번 찾으면 늦게 온 앞 응답이 뒤 결과를 덮지 않게, 마지막 요청의 번호만 그린다
  let latestTicket = 0;

  function showStatus(text, loading) {
    spinner.classList.toggle('d-none', !loading);
    message.textContent = text;
  }

  function clearResults() {
    list.replaceChildren();
    empty.classList.add('d-none');
    hideError(errorBox);
  }

  function render(data, query) {
    clearResults();
    if (data.items.length === 0) {
      emptyText.textContent = `‘${query}’에 맞는 자격증이 없습니다.`;
      empty.classList.remove('d-none');
      showStatus('', false);
      return;
    }
    for (const cert of data.items) {
      list.append(certItem(cert));
    }
    showStatus(data.hasMore
      ? `${data.items.length}개까지만 보여 줍니다. 찾는 자격증이 없으면 이름을 더 자세히 적어 보세요.`
      : `${data.items.length}개를 찾았습니다.`, false);
  }

  function certItem(cert) {
    const item = template.content.firstElementChild.cloneNode(true);
    item.querySelector('[data-name]').textContent = cert.name;
    item.querySelector('[data-meta]').textContent = cert.field ? `${cert.qualification} · ${cert.field}` : cert.qualification;
    const addButton = item.querySelector('[data-add]');
    addButton.dataset.add = cert.jmCd;
    addButton.setAttribute('aria-label', `${cert.name} 담기`);
    if (cert.added) {
      addButton.remove();
      item.querySelector('[data-added-badge]').classList.remove('d-none');
    }
    return item;
  }

  async function search(rawQuery) {
    const query = rawQuery.trim();
    if (!query) {
      clearResults();
      showStatus('', false);
      showError(errorBox, '찾을 자격증 이름을 적어 주세요. 예: 정보처리');
      input.focus();
      return;
    }
    const ticket = ++latestTicket;
    hideError(errorBox);
    showStatus('찾는 중…', true);
    searchButton.disabled = true;
    try {
      const response = await fetch(`${form.dataset.api}?q=${encodeURIComponent(query)}`, {
        headers: { Accept: 'application/json' },
      });
      const data = await response.json().catch(() => null);
      if (ticket !== latestTicket) {
        return;
      }
      if (response.ok && data) {
        lastQuery = query;
        render(data, query);
        // 새로고침해도 같은 검색이 보이게 주소에 검색어를 남긴다 (화면은 다시 읽지 않는다)
        history.replaceState(null, '', `${window.location.pathname}?q=${encodeURIComponent(query)}`);
      } else {
        clearResults();
        showStatus('', false);
        showError(errorBox, data?.error?.message ?? `찾지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
      }
    } catch (e) {
      if (ticket === latestTicket) {
        clearResults();
        showStatus('', false);
        showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
      }
    } finally {
      if (ticket === latestTicket) {
        searchButton.disabled = false;
      }
    }
  }

  async function add(button) {
    hideError(errorBox);
    setBusy(button, true, '담는 중…');
    try {
      const response = await fetch(list.dataset.goalApi, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ jmCd: button.dataset.add }),
      });
      const data = await response.json().catch(() => null);
      if (response.status === 201 && data) {
        button.querySelector('[data-label]').textContent = '일정 받는 중…';
        await receiveScheduleQuietly(`${form.dataset.api}/${encodeURIComponent(data.jmCd)}/refresh`);
        const params = new URLSearchParams({ q: lastQuery, added: data.jmCd });
        window.location.replace(`${window.location.pathname}?${params}`);
        return;
      }
      showError(errorBox, data?.error?.message ?? `담지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
  }

  form.addEventListener('submit', (event) => {
    event.preventDefault();
    search(input.value);
  });

  list.addEventListener('click', (event) => {
    const button = event.target.closest('[data-add]');
    if (button && !button.disabled) {
      add(button);
    }
  });

  if (input.value.trim()) {
    search(input.value);
  }
}

/** 담은 것 빼기: DELETE /api/goals/{종목코드} → 204(뺐음)나 404(이미 없음)이면 검색어는 그대로 두고 화면을 다시 읽는다. */
function setUpGoalList(list) {
  if (!list) {
    return;
  }
  const errorBox = document.querySelector('[data-goal-error]');

  list.addEventListener('click', async (event) => {
    const button = event.target.closest('[data-remove]');
    if (!button || button.disabled) {
      return;
    }
    hideError(errorBox);
    setBusy(button, true, '빼는 중…');
    try {
      const response = await fetch(`${list.dataset.api}/${encodeURIComponent(button.dataset.remove)}`, {
        method: 'DELETE',
        headers: { Accept: 'application/json' },
      });
      if (response.status === 204 || response.status === 404) {
        const query = new URLSearchParams(window.location.search).get('q');
        window.location.replace(query ? `${window.location.pathname}?${new URLSearchParams({ q: query })}` : window.location.pathname);
        return;
      }
      const data = await response.json().catch(() => null);
      showError(errorBox, data?.error?.message ?? `빼지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
  });
}

/**
 * 자격증 일정표: 받은 지 하루가 지났거나 한 번도 받지 않은 해가 있으면(data-needs-refresh) 화면을 연 뒤 새로 받는다.
 * 200(받음)이나 502(받지 못함. 실패가 기록되어 다시 읽은 화면이 그 상태를 보여 줌)이면 서버가 그린 화면을 다시 읽는다.
 * 다시 읽은 화면은 needsRefresh가 false라서 되풀이되지 않는다 (FetchPolicy: 성공 뒤 24시간, 실패 뒤 10분은 다시 받지 않음).
 * [다시 시도]는 {"retry": true}를 보내 실패 뒤 10분 기다림을 건너뛴다.
 */
function setUpCertSchedule(box) {
  if (!box) {
    return;
  }
  const status = box.querySelector('[data-refresh-status]');
  const errorBox = box.querySelector('[data-refresh-error]');
  const retryButtons = box.querySelectorAll('[data-retry]');

  /** 화면을 다시 읽게 되면 true. */
  async function refresh(retry) {
    hideError(errorBox);
    retryButtons.forEach((b) => { b.disabled = true; });
    try {
      const response = await postRefresh(box.dataset.refreshApi, retry);
      if (response.status === 200 || response.status === 502) {
        window.location.reload();
        return true;
      }
      const data = await response.json().catch(() => null);
      showRefreshFailure(data?.error?.message ?? `일정을 확인하지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showRefreshFailure('서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    retryButtons.forEach((b) => { b.disabled = false; });
    return false;
  }

  /** 돌던 표시를 멈추고, "확인하는 중"이던 해의 문장을 바꾼다. 까닭은 오류 상자에 쓴다. */
  function showRefreshFailure(message) {
    status.replaceChildren();
    showError(errorBox, message);
    box.querySelectorAll('[data-pending-spinner]').forEach((spinner) => spinner.remove());
    box.querySelectorAll('[data-pending-text]').forEach((text) => { text.textContent = '일정을 확인하지 못했습니다'; });
  }

  box.addEventListener('click', async (event) => {
    const button = event.target.closest('[data-retry]');
    if (!button || button.disabled) {
      return;
    }
    setBusy(button, true, '받는 중…');
    const reloading = await refresh(true);
    if (!reloading) {
      setBusy(button, false);
    }
  });

  if (box.dataset.needsRefresh === 'true') {
    refresh(false);
  }
}

/**
 * 첫 화면: 받은 지 하루가 지났거나 한 번도 받지 않은 자격증(data-refresh-certs)이 있으면, 저장된 일정으로 그린 화면을
 * 먼저 보여 주고 하나씩 새로 받는다 (PLAN.md 6.3 R4). 외부 API를 한꺼번에 여러 번 부르지 않도록 차례로 부른다.
 * 하나라도 200(받음)이나 502(받지 못함, 실패가 기록됨)이면 모두 끝난 뒤 서버가 그린 화면을 다시 읽는다.
 * 다시 읽은 화면에서는 그 자격증이 data-refresh-certs에 없으므로 되풀이되지 않는다 (FetchPolicy).
 */
function setUpHomeRefresh(box) {
  if (!box) {
    return;
  }
  const certs = box.dataset.refreshCerts.split(' ').filter(Boolean);
  if (certs.length === 0) {
    return;
  }
  const status = box.querySelector('[data-refresh-status]');
  const text = box.querySelector('[data-refresh-text]');
  const errorBox = box.querySelector('[data-refresh-error]');

  async function refreshAll() {
    let received = false;
    let failure = null;
    for (const [index, jmCd] of certs.entries()) {
      if (certs.length > 1) {
        text.textContent = `새 일정이 있는지 확인하는 중… (${index + 1}/${certs.length})`;
      }
      try {
        const response = await postRefresh(`${box.dataset.refreshApi}/${encodeURIComponent(jmCd)}/refresh`, false);
        if (response.status === 200 || response.status === 502) {
          received = true;
          continue;
        }
        const data = await response.json().catch(() => null);
        failure = data?.error?.message ?? `일정을 확인하지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`;
      } catch (e) {
        // 서버에 닿지 않으면 남은 자격증도 같으므로 멈춘다
        failure = '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 새로고침하세요.';
        break;
      }
    }
    if (received) {
      window.location.reload();
      return;
    }
    status.replaceChildren();
    showError(errorBox, failure);
    box.querySelectorAll('[data-pending-spinner]').forEach((spinner) => spinner.remove());
    box.querySelectorAll('[data-pending-text]').forEach((pending) => { pending.textContent = '일정을 확인하지 못했습니다'; });
  }

  refreshAll();
}

/** POST /api/certs/{종목코드}/refresh. retry이면 본문 {"retry": true}를 보낸다. */
function postRefresh(url, retry, signal) {
  const options = { method: 'POST', headers: { Accept: 'application/json' }, signal };
  if (retry) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify({ retry: true });
  }
  return fetch(url, options);
}

/**
 * 방금 담은 자격증의 일정을 받아 둔다 (PLAN.md 6.3 R3 → R4). 결과는 보지 않는다:
 * 담기는 이미 끝났고, 받지 못했으면 일정표를 열 때 다시 확인해 그 상태를 보여 준다.
 */
async function receiveScheduleQuietly(url) {
  const controller = new AbortController();
  // 외부 API가 느리면(한 해에 최대 15초) "담았습니다" 화면을 오래 미루지 않는다.
  // [가정] 브라우저가 기다리기를 그만둬도 서버는 받기를 마치고 저장한다.
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    await postRefresh(url, false, controller.signal);
  } catch (e) {
    // 위 설명대로 일부러 넘긴다
  } finally {
    clearTimeout(timer);
  }
}

function showError(box, message) {
  box.textContent = message;
  box.classList.remove('d-none');
}

function hideError(box) {
  box.textContent = '';
  box.classList.add('d-none');
}
