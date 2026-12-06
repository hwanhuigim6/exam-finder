// 틈새시험 — 화면의 버튼이 우리 REST API를 부르는 코드.
// 화면을 JavaScript로 다시 그리지 않는다. 성공하면 서버가 그린 화면(JSP)을 다시 읽는다 (PLAN.md 3.3).

'use strict';

document.addEventListener('DOMContentLoaded', () => {
  setUpPeriodForm(document.querySelector('[data-period-form]'));
  setUpPeriodList(document.querySelector('[data-period-list]'));
  showPeriodChange();
  setUpCertFilter(document.querySelector('[data-cert-filter]'));
  setUpCertCatalog(document.querySelector('[data-cert-catalog]'));
  setUpGoalList(document.querySelector('[data-goal-list]'));
  setUpCertSchedule(document.querySelector('[data-cert-schedule]'));
  setUpHomeRefresh(document.querySelector('[data-home-refresh]'));
  setUpSample(document.querySelector('[data-sample]'));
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
  setUpRangeCalendar(form.querySelector('[data-range-calendar]'), start, end, {
    today: form.dataset.today,
    bands: bandsFrom(document.querySelectorAll('[data-period-list] [data-period-id]')),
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

/**
 * 넣은 기간 고치기·지우기.
 * 고치기: [고치기]를 누르면 그 카드 안에 입력칸을 열고, PUT /api/periods/{id} → 200이면 ?updated=ID 로 화면을 다시 읽는다.
 * 지우기: 확인 창 뒤 DELETE /api/periods/{id} → 204(지웠음)나 404(이미 없음)이면 ?deleted=1 로 화면을 다시 읽는다.
 */
function setUpPeriodList(list) {
  if (!list) {
    return;
  }
  const template = document.getElementById('period-edit-template');
  const listError = document.querySelector('[data-period-error]');
  const today = list.dataset.today;

  list.addEventListener('click', (event) => {
    const button = event.target.closest('[data-edit], [data-delete]');
    if (!button || button.disabled) {
      return;
    }
    const item = button.closest('[data-period-id]');
    if (button.matches('[data-edit]')) {
      openEditor(item);
    } else {
      remove(item, button);
    }
  });

  function openEditor(item) {
    closeEditor(false); // 한 번에 한 카드만 연다
    hideError(listError);
    const form = template.content.firstElementChild.cloneNode(true);
    // label과 입력칸을 잇는 id는 카드마다 달라야 한다
    form.querySelectorAll('[data-label-for]').forEach((label) => {
      const field = form.elements.namedItem(label.dataset.labelFor);
      field.id = `period-${item.dataset.periodId}-${label.dataset.labelFor}`;
      label.htmlFor = field.id;
    });
    const name = form.elements.namedItem('name');
    const start = form.elements.namedItem('startDate');
    const end = form.elements.namedItem('endDate');
    name.value = item.dataset.name;
    start.value = item.dataset.start;
    end.value = item.dataset.end;
    // 이미 시작한 기간(방학 중)은 지난 시작일을 그대로 둘 수 있다. 서버도 끝나는 날만 오늘 이후인지 본다.
    start.min = item.dataset.start < today ? item.dataset.start : today;
    end.min = laterDate(start.value, today);
    form.dataset.today = today;

    start.addEventListener('change', () => {
      end.min = laterDate(start.value || start.min, today);
      if (end.value && start.value && end.value < start.value) {
        end.value = start.value;
      }
    });
    form.querySelector('[data-cancel]').addEventListener('click', () => closeEditor(true));
    form.addEventListener('keydown', (event) => {
      if (event.key === 'Escape') {
        closeEditor(true);
      }
    });
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      save(item, form);
    });

    item.classList.add('ef-period-editing');
    item.append(form);
    const others = [...list.querySelectorAll('[data-period-id]')].filter((other) => other !== item);
    setUpRangeCalendar(form.querySelector('[data-range-calendar]'), start, end, { today, bands: bandsFrom(others) });
    name.focus();
  }

  /** 열린 입력칸을 닫는다. focusBack이면 그 카드의 [고치기]로 초점을 돌린다(키보드 사용자가 제자리에 있도록). */
  function closeEditor(focusBack) {
    const form = list.querySelector('.ef-period-edit');
    if (!form) {
      return;
    }
    const item = form.closest('[data-period-id]');
    form.remove();
    item.classList.remove('ef-period-editing');
    if (focusBack) {
      item.querySelector('[data-edit]').focus();
    }
  }

  async function save(item, form) {
    const errorBox = form.querySelector('[data-form-error]');
    const button = form.querySelector('[data-submit]');
    hideError(errorBox);
    if (!form.checkValidity()) {
      showError(errorBox, firstInvalidMessage(form));
      return;
    }
    setBusy(button, true, '저장하는 중…');
    try {
      const response = await fetch(`${list.dataset.api}/${item.dataset.periodId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({
          name: form.elements.namedItem('name').value,
          startDate: form.elements.namedItem('startDate').value,
          endDate: form.elements.namedItem('endDate').value,
        }),
      });
      if (response.status === 200) {
        window.location.replace(`${window.location.pathname}?updated=${encodeURIComponent(item.dataset.periodId)}`);
        return;
      }
      const data = await response.json().catch(() => null);
      // 404: 다른 탭에서 이미 지운 기간이다
      showError(errorBox, response.status === 404
        ? '이미 지워진 기간입니다. 화면을 새로고침하면 지금 목록이 보입니다.'
        : data?.error?.message ?? `저장하지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
  }

  async function remove(item, button) {
    hideError(listError);
    if (!window.confirm(`‘${item.dataset.name}’ 기간을 지울까요? 되돌릴 수 없습니다.`)) {
      return;
    }
    setBusy(button, true, '지우는 중…');
    try {
      const response = await fetch(`${list.dataset.api}/${item.dataset.periodId}`, {
        method: 'DELETE',
        headers: { Accept: 'application/json' },
      });
      // 404는 다른 탭에서 이미 지운 경우다. 어느 쪽이든 목록에서 없어졌으므로 다시 읽는다.
      if (response.status === 204 || response.status === 404) {
        window.location.replace(`${window.location.pathname}?deleted=1`);
        return;
      }
      const data = await response.json().catch(() => null);
      showError(listError, data?.error?.message ?? `지우지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(listError, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
    listError.scrollIntoView({ block: 'nearest' });
  }
}

/**
 * 기간을 넣거나 고치거나 지운 뒤 다시 읽은 비는 기간 화면에서, 그 기간(지웠으면 알림)이 보이게 내려간다.
 * 목록이 달력 아래에 있어서 휴대폰에서는 그냥 두면 보이지 않는다.
 */
function showPeriodChange() {
  showJustAdded(document.querySelector('.ef-period-new') ?? document.querySelector('[data-change-notice]'));
}

/** yyyy-MM-dd 두 개 중 늦은 날. 이 형식은 글자 순서가 날짜 순서와 같다. */
function laterDate(a, b) {
  return a > b ? a : b;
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
    // 최소값이 오늘이면 지난 날짜를 고른 것이고, 오늘보다 뒤라면 시작하는 날보다 앞을 고른 것이다.
    // 고치기에서 이미 시작한 기간의 시작일 최소값은 원래 시작일(오늘 전)이므로, 그보다 앞도 지난 날짜다.
    const today = form.dataset.today;
    return field.min <= today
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

/* ── 기간 달력 (PLAN.md 12장 결정 6) ─────────────────────────────
 * 시작하는 날을 누르고 끝나는 날을 누르면 그 사이를 칠한다. 날짜 입력칸 두 개와 함께 움직인다:
 * 달력에서 고르면 입력칸에 들어가고, 입력칸을 고치면 달력이 따라온다.
 * 달력의 날짜 버튼은 마우스와 손가락으로 쓴다. 키보드와 화면 읽기 프로그램은 아래 날짜 입력칸을 쓰므로
 * 날짜 버튼 부분은 aria-hidden으로 두고 Tab 순서에서 뺀다(같은 일을 두 번 거치지 않도록).
 * 고른 기간을 적는 한 줄(ef-cal-status)은 숨기지 않고 바뀔 때 읽어 준다.
 * 날짜는 yyyy-MM-dd 글자로 다룬다. 이 형식은 글자 순서가 날짜 순서와 같아서 그대로 비교할 수 있다.
 */
const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];
/** PeriodRules.MAX_DAYS와 같다. 한 기간은 1년(윤년이면 366일)까지. */
const PERIOD_MAX_DAYS = 366;
/**
 * 달력 칸이 이 너비(px)보다 넓으면 두 달을 나란히 보여 준다. 한 달이 약 220px이면 날짜 칸이 31px로 마우스로 누를 만하다.
 * 1024px 화면의 시험 찾기 조건 칸(488px)에서 두 달이 보이게 정했다. 휴대폰(375px)은 한 달이다.
 */
const TWO_MONTHS_MIN_WIDTH = 460;

/**
 * @param {HTMLElement} box 달력을 그릴 빈 칸
 * @param {HTMLInputElement} startInput 시작하는 날 입력칸. 이 칸의 min보다 앞은 고를 수 없다
 * @param {HTMLInputElement} endInput 끝나는 날 입력칸
 * @param {{today: string, bands?: {start: string, end: string, name: string}[], onPicked?: function(string, string)}} options
 *   bands는 흐린 띠로 보여 줄 넣어 둔 기간이고, onPicked는 끝나는 날까지 고르면 부른다
 */
function setUpRangeCalendar(box, startInput, endInput, options) {
  if (!box) {
    return;
  }
  const today = options.today;
  const bands = options.bands ?? [];
  let start = null;
  let end = null;
  let hovered = null;
  let notice = null;
  let monthCount = 0;
  let firstMonth = null; // 맨 왼쪽 달의 1일
  let writing = false; // 달력이 입력칸에 쓰는 중이면 입력칸의 change를 달력이 다시 읽지 않는다

  box.classList.add('ef-cal');
  box.innerHTML = `
    <div class="ef-cal-body" aria-hidden="true">
      <button type="button" class="ef-cal-nav ef-cal-prev" data-cal-move="-1" tabindex="-1" title="앞 달"><i class="bi bi-chevron-left"></i></button>
      <button type="button" class="ef-cal-nav ef-cal-next" data-cal-move="1" tabindex="-1" title="다음 달"><i class="bi bi-chevron-right"></i></button>
      <div class="ef-cal-months" data-cal-months></div>
      ${bands.length > 0 ? '<div class="ef-cal-legend"><span class="ef-cal-key ef-cal-key-saved"></span>넣어 둔 기간</div>' : ''}
    </div>
    <p class="ef-cal-status" aria-live="polite" data-cal-status></p>`;
  const months = box.querySelector('[data-cal-months]');
  const status = box.querySelector('[data-cal-status]');

  /** 고를 수 있는 가장 이른 날. 고치기에서 이미 시작한 기간이면 원래 시작일이다(setUpPeriodList). */
  function earliest() {
    return startInput.min || today;
  }

  function readInputs() {
    start = validDate(startInput.value);
    end = start ? validDate(endInput.value) : null;
    if (end && end < start) {
      end = null;
    }
    notice = null;
  }

  function writeInputs() {
    startInput.value = start ?? '';
    endInput.value = end ?? '';
    // 입력칸에 걸린 다른 일(끝나는 날의 min 맞추기 등)도 손으로 고친 것처럼 돌게 한다
    writing = true;
    startInput.dispatchEvent(new Event('change', { bubbles: true }));
    writing = false;
  }

  /** 보이는 달을 다시 만든다. 달 수(1·2)나 맨 왼쪽 달이 바뀔 때만 부른다. */
  function build() {
    months.style.setProperty('--ef-cal-count', monthCount);
    months.innerHTML = Array.from({ length: monthCount }, (_, i) => monthHtml(addMonths(firstMonth, i))).join('');
    paint();
  }

  /** 날짜 버튼의 모양(고른 기간, 넣어 둔 기간, 오늘, 고를 수 없는 날)과 아래 한 줄을 지금 상태에 맞춘다. */
  function paint() {
    const min = earliest();
    // 시작하는 날만 고른 채 마우스를 올리면 그 날까지 미리 칠해 본다
    const previewEnd = start && !end && hovered && hovered >= start && hovered >= today ? hovered : null;
    const last = end ?? previewEnd;
    box.classList.toggle('ef-cal-previewing', Boolean(previewEnd));
    box.classList.toggle('ef-cal-joined', Boolean(start && last && last > start));
    months.querySelectorAll('[data-date]').forEach((button) => {
      const date = button.dataset.date;
      const band = bands.find((b) => b.start <= date && date <= b.end);
      button.disabled = date < min;
      button.title = band ? `넣어 둔 기간: ${band.name}` : '';
      button.classList.toggle('ef-cal-today', date === today);
      button.classList.toggle('ef-cal-saved', Boolean(band));
      button.classList.toggle('ef-cal-start', date === start);
      button.classList.toggle('ef-cal-end', date === last);
      button.classList.toggle('ef-cal-in-range', Boolean(start && last && start < date && date < last));
    });
    box.querySelector('[data-cal-move="-1"]').disabled = firstMonth <= monthOf(min);
    status.classList.toggle('ef-cal-status-warn', Boolean(notice));
    status.textContent = statusText();
  }

  function statusText() {
    if (notice) {
      return notice;
    }
    if (!start) {
      return '달력에서 시작하는 날을 누르세요.';
    }
    if (!end) {
      return `${koreanDate(start, true)}부터 · 끝나는 날을 누르세요 (하루만이면 같은 날을 한 번 더)`;
    }
    return `${periodRangeText(start, end)} · ${dayCount(start, end)}일`;
  }

  function pick(date) {
    if (!start || end || date < start || date < today) {
      // 새로 고르기 시작한다. 이미 시작한 기간을 고칠 때 오늘 전의 날을 누르면 그 날이 시작하는 날이 된다.
      start = date;
      end = null;
      notice = null;
    } else if (dayCount(start, date) > PERIOD_MAX_DAYS) {
      notice = `한 기간은 ${PERIOD_MAX_DAYS}일까지 고를 수 있습니다. 끝나는 날을 더 앞에서 눌러 주세요.`;
      paint();
      return;
    } else {
      end = date;
      notice = null;
    }
    writeInputs();
    paint();
    if (end && options.onPicked) {
      options.onPicked(start, end);
    }
  }

  function move(step) {
    firstMonth = addMonths(firstMonth, step);
    build();
  }

  /** 시작하는 날이 보이는 달에 없으면 그 달로 옮긴다. */
  function showStart() {
    const visibleUntil = addMonths(firstMonth, monthCount);
    if (start && (start < firstMonth || start >= visibleUntil)) {
      firstMonth = monthOf(start);
      build();
    } else {
      paint();
    }
  }

  box.addEventListener('click', (event) => {
    const button = event.target.closest('button');
    if (!button || button.disabled) {
      return;
    }
    if (button.dataset.calMove) {
      move(Number(button.dataset.calMove));
    } else if (button.dataset.date) {
      pick(button.dataset.date);
    }
  });
  months.addEventListener('mouseover', (event) => {
    const date = event.target.closest('[data-date]')?.dataset.date ?? null;
    if (date !== hovered) {
      hovered = date;
      if (start && !end) {
        paint();
      }
    }
  });
  months.addEventListener('mouseleave', () => {
    hovered = null;
    paint();
  });
  for (const input of [startInput, endInput]) {
    input.addEventListener('change', () => {
      if (writing) {
        return; // 달력에서 누른 것이다. 보던 달에 그대로 둔다
      }
      readInputs();
      showStart();
    });
  }
  // 놓인 자리의 너비에 따라 한 달이나 두 달을 보여 준다(휴대폰, 카드 안의 고치기 칸)
  new ResizeObserver(() => {
    const count = box.clientWidth >= TWO_MONTHS_MIN_WIDTH ? 2 : 1;
    if (count !== monthCount) {
      monthCount = count;
      build();
    }
  }).observe(box);

  readInputs();
  firstMonth = monthOf(start ?? today);
  monthCount = box.clientWidth >= TWO_MONTHS_MIN_WIDTH ? 2 : 1;
  build();
}

/** 한 달 치 날짜 버튼. 글자는 모두 숫자와 고정된 말이라 innerHTML로 만든다. */
function monthHtml(firstDay) {
  const first = toUtcDate(firstDay);
  const year = first.getUTCFullYear();
  const month = first.getUTCMonth();
  const offset = first.getUTCDay();
  const length = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
  let cells = WEEKDAYS.map((name, i) => `<span class="ef-cal-weekday ${weekendClass(i)}">${name}</span>`).join('');
  cells += '<span></span>'.repeat(offset);
  for (let day = 1; day <= length; day++) {
    const date = `${firstDay.slice(0, 8)}${String(day).padStart(2, '0')}`;
    cells += `<button type="button" class="ef-cal-day ${weekendClass((offset + day - 1) % 7)}" data-date="${date}" tabindex="-1"><span>${day}</span></button>`;
  }
  return `<div class="ef-cal-month"><div class="ef-cal-title">${year}년 ${month + 1}월</div><div class="ef-cal-grid">${cells}</div></div>`;
}

function weekendClass(weekday) {
  return weekday === 0 ? 'ef-cal-sun' : weekday === 6 ? 'ef-cal-sat' : '';
}

/** 화면에 있는 기간 요소들(data-start, data-end, data-name)을 달력의 흐린 띠로 바꾼다. */
function bandsFrom(elements) {
  return [...elements].map((el) => ({ start: el.dataset.start, end: el.dataset.end, name: el.dataset.name }));
}

/** yyyy-MM-dd이고 달력에 있는 날(2월 30일은 아님)이면 그대로, 아니면 null. */
function validDate(text) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(text ?? '')) {
    return null;
  }
  const date = toUtcDate(text);
  return !Number.isNaN(date.getTime()) && isoDate(date) === text ? text : null;
}

/** 날짜 계산은 UTC 자정으로 한다. 쓰는 사람의 시간대나 서머타임 때문에 하루가 밀리지 않게. */
function toUtcDate(text) {
  return new Date(`${text}T00:00:00Z`);
}

function isoDate(date) {
  return date.toISOString().slice(0, 10);
}

function monthOf(date) {
  return `${date.slice(0, 8)}01`;
}

/** 어느 달의 1일에 달 수를 더한다. 1일에만 쓰므로 달마다 날 수가 달라도 밀리지 않는다. */
function addMonths(firstDay, count) {
  const date = toUtcDate(firstDay);
  date.setUTCMonth(date.getUTCMonth() + count);
  return isoDate(date);
}

/** 시작일과 종료일을 모두 넣은 날 수 (PeriodRules.days와 같다). */
function dayCount(start, end) {
  return Math.round((toUtcDate(end) - toUtcDate(start)) / 86400000) + 1;
}

/** 예: "2026년 12월 21일 (월)", withYear가 아니면 "12월 21일 (월)" */
function koreanDate(text, withYear) {
  const date = toUtcDate(text);
  const year = withYear ? `${date.getUTCFullYear()}년 ` : '';
  return `${year}${date.getUTCMonth() + 1}월 ${date.getUTCDate()}일 (${WEEKDAYS[date.getUTCDay()]})`;
}

/** PeriodView.rangeText와 같은 모양: 같은 해면 끝 날짜의 연도를 빼고, 하루면 날짜 하나만 쓴다. */
function periodRangeText(start, end) {
  if (start === end) {
    return koreanDate(start, true);
  }
  return `${koreanDate(start, true)} – ${koreanDate(end, start.slice(0, 4) !== end.slice(0, 4))}`;
}

/**
 * 시험 찾기 조건 (PLAN.md 12장 결정 6).
 * - 비는 기간: 달력에서 끝나는 날까지 고르면 바로 찾는다. 날짜 입력칸에 적었으면 [찾기]를 누른다.
 *   시작하는 날과 끝나는 날 중 하나만 있으면 찾지 않고 알린다.
 * - 분야: 마우스나 손가락으로 고르면 바로 찾는다. 키보드 화살표로 고를 때는 한 칸 움직일 때마다 화면이 바뀌지 않게
 *   [찾기]를 눌러야 찾는다. (Windows의 Chrome은 닫힌 목록에서 화살표를 누를 때마다 change를 보낸다.)
 */
function setUpCertFilter(form) {
  if (!form) {
    return;
  }
  const from = form.elements.namedItem('from');
  const to = form.elements.namedItem('to');
  const errorBox = form.querySelector('[data-filter-error]');
  setUpRangeCalendar(form.querySelector('[data-range-calendar]'), from, to, {
    today: form.dataset.today,
    bands: bandsFrom(form.querySelectorAll('[data-saved-period]')),
    onPicked: () => form.requestSubmit(),
  });
  form.addEventListener('submit', (event) => {
    hideError(errorBox);
    if (Boolean(from.value) === Boolean(to.value)) {
      return;
    }
    event.preventDefault();
    showError(errorBox, from.value
      ? '끝나는 날도 골라 주세요. 기간 없이 찾으려면 시작하는 날을 지워 주세요.'
      : '시작하는 날도 골라 주세요.');
  });

  const select = form.elements.namedItem('group');
  let choseWithKeyboard = false;
  select.addEventListener('keydown', () => { choseWithKeyboard = true; });
  select.addEventListener('pointerdown', () => { choseWithKeyboard = false; });
  select.addEventListener('change', () => {
    if (!choseWithKeyboard) {
      form.requestSubmit();
    }
  });
}

/**
 * 자격증 목록의 [담기]: POST /api/goals → 201이면 그 자격증의 일정을 받아 두고,
 * 기간을 고른 채였으면 그 기간도 저장한 뒤(savePickedPeriod), 같은 조건에 ?added=종목코드 를 붙여
 * 화면을 다시 읽고 그 줄로 간다.
 * 오류는 누른 줄 바로 아래에 보여 준다. 목록이 길어서 화면 위쪽에 두면 보이지 않는다.
 */
function setUpCertCatalog(catalog) {
  if (!catalog) {
    return;
  }
  showJustAdded(catalog.querySelector('.ef-cert-new'));

  function rowError(row) {
    let box = row.querySelector('[data-row-error]');
    if (!box) {
      box = document.createElement('div');
      box.className = 'alert alert-danger py-2 small mb-0 ef-cert-error d-none';
      box.setAttribute('role', 'alert');
      box.dataset.rowError = '';
      row.append(box);
    }
    return box;
  }

  catalog.addEventListener('click', async (event) => {
    const button = event.target.closest('[data-add]');
    if (!button || button.disabled) {
      return;
    }
    const errorBox = rowError(button.closest('li'));
    hideError(errorBox);
    setBusy(button, true, '담는 중…');
    try {
      const response = await fetch(catalog.dataset.goalApi, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ jmCd: button.dataset.add }),
      });
      const data = await response.json().catch(() => null);
      if (response.status === 201 && data) {
        button.querySelector('[data-label]').textContent = '일정 받는 중…';
        await receiveScheduleQuietly(`${catalog.dataset.certApi}/${encodeURIComponent(data.jmCd)}/refresh`);
        reloadCertsPage(data.jmCd, await savePickedPeriod(catalog));
        return;
      }
      showError(errorBox, data?.error?.message ?? `담지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
    } catch (e) {
      showError(errorBox, '서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
    }
    setBusy(button, false);
  });
}

/**
 * 시험 찾기에서 기간을 고른 채 담으면 그 기간도 비는 기간으로 저장한다 (PLAN.md 12장 결정 6).
 * 이름은 "비는 기간 12.21–2.28"이고 비는 기간 화면에서 고칠 수 있다. 같은 날짜의 기간이 이미 있으면 저장하지 않는다.
 * 담기는 이미 끝났으므로 여기서 실패해도 오류를 띄우지 않고, 다시 읽은 화면이 "저장하지 못했습니다"를 알린다.
 * @returns {Promise<string|null>} '1' 저장함, '0' 저장하지 못함, null 저장할 것이 없음(기간을 고르지 않았거나 이미 있음)
 */
async function savePickedPeriod(catalog) {
  const { periodApi, periodFrom, periodTo, periodName, periodSaved } = catalog.dataset;
  if (!periodFrom || periodSaved === 'true') {
    return null;
  }
  try {
    const response = await fetch(periodApi, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ name: periodName, startDate: periodFrom, endDate: periodTo }),
    });
    if (response.status === 201) {
      return '1';
    }
    const data = await response.json().catch(() => null);
    return response.status === 409 && data?.error?.code === 'DUPLICATE_PERIOD' ? null : '0';
  } catch (e) {
    return '0';
  }
}

/**
 * 다시 읽은 화면에서 방금 바뀐 줄(담은 자격증, 넣거나 고친 기간)이 보이게 내려간다. 이미 보이면 움직이지 않는다
 * (위쪽 알림이 보이게). 주소의 #아이디 로 내려가게 해 보았으나 브라우저가 내려가지 않은 경우가 있어서(12.6 확인) 직접 내려간다.
 */
function showJustAdded(row) {
  if (!row) {
    return;
  }
  const box = row.getBoundingClientRect();
  if (box.top < 0 || box.bottom > window.innerHeight) {
    row.scrollIntoView({ block: 'center' });
  }
}

/**
 * 시험 찾기 화면을 같은 조건(from, to, group, q)으로 다시 읽는다. added가 있으면 ?added=종목코드 를,
 * periodSaved('1' 또는 '0')가 있으면 &periodSaved= 를 붙인다.
 */
function reloadCertsPage(added, periodSaved) {
  const current = new URLSearchParams(window.location.search);
  const params = new URLSearchParams();
  for (const key of ['from', 'to', 'group', 'q']) {
    if (current.get(key)) {
      params.set(key, current.get(key));
    }
  }
  if (added) {
    params.set('added', added);
  }
  if (periodSaved) {
    params.set('periodSaved', periodSaved);
  }
  const query = params.toString();
  window.location.replace(window.location.pathname + (query ? `?${query}` : ''));
}

/** 담은 것 빼기: DELETE /api/goals/{종목코드} → 204(뺐음)나 404(이미 없음)이면 찾기 조건은 그대로 두고 화면을 다시 읽는다. */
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
        reloadCertsPage();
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
 * [다시 시도]는 {"retry": true}를 보내 위 두 규칙과 상관없이 언제나 새로 받는다 (PLAN.md 12장 결정 5).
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
 * 첫 화면의 일정 받기 (PLAN.md 6.3 R4). 외부 API를 한꺼번에 여러 번 부르지 않도록 자격증을 하나씩 차례로 부른다.
 * - 저절로: 받은 지 하루가 지났거나 한 번도 받지 않은 자격증(data-refresh-certs)이 있으면, 저장된 일정으로 그린 화면을
 *   먼저 보여 주고 새로 받는다. 다시 읽은 화면에서는 그 자격증이 data-refresh-certs에 없으므로 되풀이되지 않는다 (FetchPolicy).
 * - [다시 시도]: 받지 못한 알림의 자격증(data-retry-certs)을 {"retry": true}로 받는다. 언제 받았든 새로 받는다 (PLAN.md 12장 결정 5).
 * 하나라도 200(받음)이나 502(받지 못함, 실패가 기록됨)이면 모두 끝난 뒤 서버가 그린 화면을 다시 읽는다.
 * 받는 동안에는 [다시 시도]를 모두 잠가 같은 자격증을 겹쳐 부르지 않는다.
 */
function setUpHomeRefresh(box) {
  if (!box) {
    return;
  }
  const status = box.querySelector('[data-refresh-status]');
  const text = box.querySelector('[data-refresh-text]');
  const errorBox = box.querySelector('[data-refresh-error]');
  const retryButtons = box.querySelectorAll('[data-retry]');

  /**
   * certs를 차례로 받는다. 화면을 다시 읽게 되면 true, 아니면 까닭을 오류 상자에 쓰고 false.
   * showProgress(index)는 자격증이 둘 이상일 때 하나를 부르기 전마다 불린다.
   */
  async function refreshInTurn(certs, retry, showProgress) {
    hideError(errorBox);
    retryButtons.forEach((b) => { b.disabled = true; });
    let received = false;
    let failure = null;
    for (const [index, jmCd] of certs.entries()) {
      if (certs.length > 1) {
        showProgress(index);
      }
      try {
        const response = await postRefresh(`${box.dataset.refreshApi}/${encodeURIComponent(jmCd)}/refresh`, retry);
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
      return true;
    }
    showError(errorBox, failure ?? '일정을 확인하지 못했습니다. 잠시 후 다시 시도하세요.');
    retryButtons.forEach((b) => { b.disabled = false; });
    return false;
  }

  box.addEventListener('click', async (event) => {
    const button = event.target.closest('[data-retry]');
    if (!button || button.disabled) {
      return;
    }
    const certs = button.dataset.retryCerts.split(' ').filter(Boolean);
    setBusy(button, true, '받는 중…');
    const reloading = await refreshInTurn(certs, true, (index) => {
      button.querySelector('[data-label]').textContent = `받는 중… (${index + 1}/${certs.length})`;
    });
    if (!reloading) {
      setBusy(button, false);
    }
  });

  const staleCerts = box.dataset.refreshCerts.split(' ').filter(Boolean);
  if (staleCerts.length > 0) {
    refreshInTurn(staleCerts, false, (index) => {
      text.textContent = `새 일정이 있는지 확인하는 중… (${index + 1}/${staleCerts.length})`;
    }).then((reloading) => {
      if (reloading) {
        return;
      }
      // 돌던 표시를 멈추고, "확인하는 중"이던 해의 문장을 바꾼다. 까닭은 오류 상자에 있다.
      status.replaceChildren();
      box.querySelectorAll('[data-pending-spinner]').forEach((spinner) => spinner.remove());
      box.querySelectorAll('[data-pending-text]').forEach((pending) => { pending.textContent = '일정을 확인하지 못했습니다'; });
    });
  }
}

/**
 * 첫 화면 [예시로 둘러보기]: 자격증을 차례로 담고(POST /api/goals) 비는 기간을 넣은 뒤(POST /api/periods) 화면을 다시 읽는다.
 * 일정은 다시 읽은 화면이 처음 받는 자격증으로 보고 하나씩 받는다(setUpHomeRefresh).
 * 이미 담았거나 같은 기간이 있으면 넘어가므로, 중간에 실패해도 다시 누르면 남은 것만 넣는다.
 */
function setUpSample(box) {
  if (!box) {
    return;
  }
  const button = box.querySelector('[data-sample-button]');
  const errorBox = document.querySelector('[data-sample-error]');

  button.addEventListener('click', async () => {
    hideError(errorBox);
    setBusy(button, true, '넣는 중…');
    try {
      for (const jmCd of box.dataset.certs.split(' ').filter(Boolean)) {
        await postUnlessExists(box.dataset.goalApi, { jmCd }, 'ALREADY_ADDED');
      }
      await postUnlessExists(box.dataset.periodApi,
        { name: box.dataset.name, startDate: box.dataset.start, endDate: box.dataset.end }, 'DUPLICATE_PERIOD');
      window.location.reload();
      return;
    } catch (e) {
      showError(errorBox, e.message);
    }
    setBusy(button, false);
  });
}

/**
 * POST해서 201(넣음)이면 끝. 409이고 오류 코드가 existsCode(이미 있음)여도 끝.
 * 그 밖에는 사용자에게 보일 문장을 담은 Error를 던진다.
 */
async function postUnlessExists(url, body, existsCode) {
  let response;
  try {
    response = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(body),
    });
  } catch (e) {
    throw new Error('서버에 연결하지 못했습니다. 인터넷 연결과 서버가 켜져 있는지 확인한 뒤 다시 시도하세요.');
  }
  if (response.status === 201) {
    return;
  }
  const data = await response.json().catch(() => null);
  if (response.status === 409 && data?.error?.code === existsCode) {
    return;
  }
  throw new Error(data?.error?.message ?? `예시를 넣지 못했습니다 (HTTP ${response.status}). 잠시 후 다시 시도하세요.`);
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
