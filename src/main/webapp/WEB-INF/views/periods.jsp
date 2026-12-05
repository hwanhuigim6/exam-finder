<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="비는 기간"/>
<c:set var="activeNav" value="periods"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- PeriodsServlet이 넘기는 값: periods(List<PeriodView>), dbError(문장), today(yyyy-MM-dd), nameMax,
     addedId(방금 추가한 기간 ID. 없으면 null)
     추가 버튼은 app.js가 POST /api/periods를 부르고, 성공하면 ?added=새 ID 로 이 화면을 다시 읽는다. --%>

<div class="ef-page-head">
  <h1>비는 기간</h1>
  <p>방학이나 휴가처럼 시험을 볼 수 있는 기간을 넣어 두세요. 담은 자격증의 시험 중 이 기간과 겹치는 것을 찾을 때 씁니다.</p>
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

<div class="row g-4">
  <div class="col-lg-5">
    <section class="ef-card" aria-labelledby="add-title">
      <h2 id="add-title" class="ef-card-title"><i class="bi bi-plus-circle" aria-hidden="true"></i>기간 추가</h2>
      <form data-period-form data-api="${ctx}/api/periods" novalidate>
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
      </form>
    </section>
  </div>

  <div class="col-lg-7">
    <section aria-labelledby="list-title">
      <div class="ef-section-head">
        <h2 id="list-title">넣은 기간</h2>
        <c:if test="${not empty periods}"><span class="ef-count">${periods.size()}개</span></c:if>
      </div>

      <c:if test="${not empty addedId}">
        <div class="alert alert-success py-2 small" role="status"><i class="bi bi-check-circle" aria-hidden="true"></i> 기간을 추가했습니다.</div>
      </c:if>

      <c:choose>
        <c:when test="${not empty dbError}">
          <p class="ef-count">위 문제를 고친 뒤 이 화면을 새로고침하면 목록이 보입니다.</p>
        </c:when>
        <c:when test="${empty periods}">
          <div class="ef-card ef-empty">
            <div class="ef-empty-icon"><i class="bi bi-calendar-plus" aria-hidden="true"></i></div>
            <h3>아직 넣은 기간이 없습니다</h3>
            <p>왼쪽(휴대폰에서는 위쪽)에서 첫 기간을 넣어 보세요. 예: 겨울방학, 여름휴가</p>
          </div>
        </c:when>
        <c:otherwise>
          <ul class="ef-period-list">
            <c:forEach var="p" items="${periods}">
              <li class="ef-period ef-period-${p.state()} ${p.id() == addedId ? 'ef-period-new' : ''}">
                <div class="ef-period-main">
                  <div class="ef-period-name"><c:out value="${p.name()}"/></div>
                  <div class="ef-period-range">${p.rangeText()}</div>
                </div>
                <div class="ef-period-meta">
                  <span class="ef-badge ef-badge-${p.state()}">${p.stateText()}</span>
                  <span class="ef-days">${p.daysText()}</span>
                </div>
              </li>
            </c:forEach>
          </ul>
        </c:otherwise>
      </c:choose>
    </section>
  </div>
</div>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
