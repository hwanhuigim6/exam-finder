// 틈새시험 — 화면의 버튼이 우리 REST API를 부르는 코드.
// 화면을 JavaScript로 다시 그리지 않는다. 성공하면 서버가 그린 화면(JSP)을 다시 읽는다 (PLAN.md 3.3).

'use strict';

document.addEventListener('DOMContentLoaded', () => {
  setUpPeriodForm(document.querySelector('[data-period-form]'));
  setUpCertSearch(document.querySelector('[data-cert-search]'));
  setUpGoalList(document.querySelector('[data-goal-list]'));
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
 * 담기: POST /api/goals → 201이면 ?q=검색어&added=종목코드 로 화면을 다시 읽는다.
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

function showError(box, message) {
  box.textContent = message;
  box.classList.remove('d-none');
}

function hideError(box) {
  box.textContent = '';
  box.classList.add('d-none');
}
