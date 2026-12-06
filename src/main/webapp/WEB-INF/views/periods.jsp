<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="비는 기간"/>
<c:set var="activeNav" value="periods"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- PeriodsServlet이 넘기는 값: periods(List<PeriodView>), dbError(문장), today(yyyy-MM-dd), nameMax,
     changedId(방금 추가하거나 고친 기간 ID. 없으면 null), changeText(방금 한 일. 없으면 null)
     추가는 app.js가 POST /api/periods를 부르고 ?added=새 ID 로, 고치기는 PUT /api/periods/{id} 뒤 ?updated=ID 로,
     지우기는 DELETE /api/periods/{id} 뒤 ?deleted=1 로 이 화면을 다시 읽는다.
     [고치기]를 누르면 app.js가 아래 period-edit-template으로 그 카드 안에 입력칸을 연다.
     data-range-calendar 자리에는 app.js가 달력을 그린다(setUpRangeCalendar). 날짜 입력칸과 함께 움직이고,
     JavaScript가 없어도 날짜 입력칸만으로 넣을 수 있다. --%>

<div class="ef-page-head">
  <h1>비는 기간</h1>
  <p>방학이나 휴가처럼 시험을 볼 수 있는 기간을 넣어 두세요. 이 기간과 겹치는 시험을 찾을 때 씁니다.</p>
</div>

<c:if test="${not empty dbError}">
  <div class="alert alert-danger d-flex gap-2 align-items-start" role="alert">
    <i class="bi bi-exclamation-octagon-fill mt-1" aria-hidden="true"></i>
    <div>
      <strong>기간을 불러오지 못했습니다.</strong>
      <div><c:out value="${dbError}"/></div>
    </div>
  </div>
</c:if>

<section class="ef-card mb-4" aria-labelledby="add-title">
  <h2 id="add-title" class="ef-card-title"><i class="bi bi-plus-circle" aria-hidden="true"></i>기간 추가</h2>
  <form data-period-form data-api="${ctx}/api/periods" data-today="${today}" novalidate>
    <div class="row g-4">
      <div class="col-lg-7">
        <div data-range-calendar></div>
      </div>
      <div class="col-lg-5">
        <div class="mb-3">
          <label for="period-name" class="form-label">이름</label>
          <input type="text" id="period-name" name="name" class="form-control" required
                 maxlength="${nameMax}" placeholder="예: 겨울방학" autocomplete="off">
        </div>
        <div class="row g-2 mb-3">
          <div class="col-sm-6">
            <label for="period-start" class="form-label">시작하는 날</label>
            <input type="date" id="period-start" name="startDate" class="form-control" required min="${today}">
          </div>
          <div class="col-sm-6">
            <label for="period-end" class="form-label">끝나는 날</label>
            <input type="date" id="period-end" name="endDate" class="form-control" required min="${today}">
          </div>
        </div>
        <p class="ef-hint">시작하는 날과 끝나는 날도 비는 날로 셉니다. 한 기간은 1년까지 넣을 수 있습니다.</p>
        <div class="alert alert-danger py-2 small d-none" role="alert" data-form-error></div>
        <button type="submit" class="btn btn-primary w-100" data-submit>
          <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
          <span data-label>추가하기</span>
        </button>
      </div>
    </div>
  </form>
</section>

<section aria-labelledby="list-title">
  <div class="ef-section-head">
    <h2 id="list-title">넣은 기간</h2>
    <c:if test="${not empty periods}"><span class="ef-count">${periods.size()}개</span></c:if>
  </div>

  <c:if test="${not empty changeText}">
    <div class="alert alert-success py-2 small" role="status" data-change-notice><i class="bi bi-check-circle" aria-hidden="true"></i> <c:out value="${changeText}"/></div>
  </c:if>
  <div class="alert alert-danger py-2 small d-none" role="alert" data-period-error></div>

  <c:choose>
    <c:when test="${not empty dbError}">
      <p class="ef-count">위 문제를 고친 뒤 이 화면을 새로고침하면 목록이 보입니다.</p>
    </c:when>
    <c:when test="${empty periods}">
      <div class="ef-card ef-empty">
        <div class="ef-empty-icon"><i class="bi bi-calendar-plus" aria-hidden="true"></i></div>
        <h3>아직 넣은 기간이 없습니다</h3>
        <p>위의 달력에서 첫 기간을 넣어 보세요. 예: 겨울방학, 여름휴가</p>
      </div>
    </c:when>
    <c:otherwise>
      <ul class="ef-period-list" data-period-list data-api="${ctx}/api/periods" data-today="${today}">
        <c:forEach var="p" items="${periods}">
          <li class="ef-period ef-period-${p.state()} ${p.id() == changedId ? 'ef-period-new' : ''}"
              data-period-id="${p.id()}" data-name="<c:out value='${p.name()}'/>"
              data-start="${p.startDate()}" data-end="${p.endDate()}">
            <div class="ef-period-main">
              <div class="ef-period-name"><c:out value="${p.name()}"/></div>
              <div class="ef-period-range">${p.rangeText()}</div>
            </div>
            <div class="ef-period-meta">
              <span class="ef-badge ef-badge-${p.state()}">${p.stateText()}</span>
              <span class="ef-days">${p.daysText()}</span>
            </div>
            <div class="ef-period-actions">
              <button type="button" class="btn btn-sm btn-outline-secondary" data-edit
                      aria-label="<c:out value='${p.name()}'/> 고치기">고치기</button>
              <button type="button" class="btn btn-sm btn-outline-danger" data-delete
                      aria-label="<c:out value='${p.name()}'/> 지우기">
                <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
                <span data-label>지우기</span>
              </button>
            </div>
          </li>
        </c:forEach>
      </ul>
      <p class="ef-hint mt-3 mb-0">지난 기간은 겹치는 시험을 찾을 때 쓰지 않습니다. 필요 없으면 지워 두세요.</p>

      <template id="period-edit-template">
        <form class="ef-period-edit" novalidate>
          <div class="row g-3">
            <div class="col-lg-7">
              <div data-range-calendar></div>
            </div>
            <div class="col-lg-5">
              <div class="mb-2">
                <label class="form-label" data-label-for="name">이름</label>
                <input type="text" name="name" class="form-control" required maxlength="${nameMax}" autocomplete="off">
              </div>
              <div class="row g-2 mb-2">
                <div class="col-sm-6">
                  <label class="form-label" data-label-for="startDate">시작하는 날</label>
                  <input type="date" name="startDate" class="form-control" required>
                </div>
                <div class="col-sm-6">
                  <label class="form-label" data-label-for="endDate">끝나는 날</label>
                  <input type="date" name="endDate" class="form-control" required>
                </div>
              </div>
              <div class="alert alert-danger py-2 small d-none" role="alert" data-form-error></div>
              <div class="d-flex justify-content-end gap-2">
                <button type="button" class="btn btn-sm btn-outline-secondary" data-cancel>취소</button>
                <button type="submit" class="btn btn-sm btn-primary" data-submit>
                  <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
                  <span data-label>저장</span>
                </button>
              </div>
            </div>
          </div>
        </form>
      </template>
    </c:otherwise>
  </c:choose>
</section>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
