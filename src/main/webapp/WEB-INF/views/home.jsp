<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="내 시험"/>
<c:set var="activeNav" value="home"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- HomeServlet이 넘기는 값: home(HomeView), dbError(문장)
     home.refreshCerts()가 있으면 app.js가 자격증마다 POST /api/certs/{종목코드}/refresh 를 하나씩 부르고,
     하나라도 받았으면(200·502) 이 화면을 다시 읽는다. 결과 카드는 common/match-list.jspf가 그린다. --%>

<div class="ef-page-head">
  <h1>내 시험</h1>
  <p>담은 자격증의 시험 중 비는 기간과 겹치는 것을, 원서접수가 급한 순서로 보여 줍니다.</p>
</div>

<c:choose>
  <c:when test="${not empty dbError}">
    <div class="alert alert-danger d-flex gap-2 align-items-start" role="alert">
      <i class="bi bi-exclamation-octagon-fill mt-1" aria-hidden="true"></i>
      <div>
        <strong>내 시험을 불러오지 못했습니다.</strong>
        <div><c:out value="${dbError}"/></div>
      </div>
    </div>
  </c:when>

  <c:when test="${home.goalCount() == 0 or home.periodCount() == 0}">
    <section class="ef-card" aria-labelledby="guide-title">
      <h2 id="guide-title" class="ef-card-title"><i class="bi bi-signpost-2" aria-hidden="true"></i>두 가지를 넣으면 겹치는 시험을 찾아 드립니다</h2>
      <ol class="ef-steps">
        <li class="ef-step ${home.goalCount() > 0 ? 'ef-step-done' : ''}">
          <span class="ef-step-num" aria-hidden="true">1</span>
          <div class="ef-step-text">
            <strong>자격증 담기</strong>
            <p>시험 일정을 보고 싶은 자격증을 찾아 담습니다.</p>
          </div>
          <c:choose>
            <c:when test="${home.goalCount() > 0}">
              <a class="ef-badge ef-badge-ongoing ef-step-action" href="${ctx}/certs"><i class="bi bi-check2" aria-hidden="true"></i> ${home.goalCount()}개 담음</a>
            </c:when>
            <c:otherwise><a class="btn btn-primary btn-sm ef-step-action" href="${ctx}/certs">자격증 담기</a></c:otherwise>
          </c:choose>
        </li>
        <li class="ef-step ${home.periodCount() > 0 ? 'ef-step-done' : ''}">
          <span class="ef-step-num" aria-hidden="true">2</span>
          <div class="ef-step-text">
            <strong>비는 기간 넣기</strong>
            <p>방학이나 휴가처럼 시험을 볼 수 있는 기간을 넣습니다.</p>
            <c:if test="${home.onlyPastPeriods()}">
              <p class="ef-step-warn">넣어 둔 기간 ${home.pastPeriodCount()}개가 모두 지났습니다. 지난 기간은 비교하지 않으니 앞으로의 기간을 넣어 주세요.</p>
            </c:if>
          </div>
          <c:choose>
            <c:when test="${home.periodCount() > 0}">
              <a class="ef-badge ef-badge-ongoing ef-step-action" href="${ctx}/periods"><i class="bi bi-check2" aria-hidden="true"></i> ${home.periodCount()}개 넣음</a>
            </c:when>
            <c:otherwise><a class="btn btn-primary btn-sm ef-step-action" href="${ctx}/periods">비는 기간 넣기</a></c:otherwise>
          </c:choose>
        </li>
        <li class="ef-step">
          <span class="ef-step-num" aria-hidden="true">3</span>
          <div class="ef-step-text">
            <strong>여기서 확인</strong>
            <p>비는 기간과 겹치는 시험을 원서접수가 급한 순서로 보여 줍니다.</p>
          </div>
        </li>
      </ol>
    </section>
  </c:when>

  <c:otherwise>
    <div data-home-refresh data-refresh-api="${ctx}/api/certs" data-refresh-certs="${home.refreshCerts()}">
      <div class="ef-refresh-status" aria-live="polite" data-refresh-status><c:if test="${not empty home.refreshCerts()}">
        <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
        <span data-refresh-text>새 일정이 있는지 확인하는 중…</span>
      </c:if></div>
      <div class="alert alert-danger py-2 small d-none" role="alert" data-refresh-error></div>

      <p class="ef-basis">자격증 ${home.goalCount()}개 · 비는 기간 ${home.periodCount()}개 · <c:out value="${home.todayText()}"/> 기준</p>

      <c:if test="${not empty home.notices()}">
        <ul class="ef-notice-list" aria-label="결과에 들어 있지 않은 일정">
          <c:forEach var="n" items="${home.notices()}">
            <li class="ef-year-state ef-year-${n.state()}">
              <c:choose>
                <c:when test="${n.state() == 'pending'}">
                  <span class="spinner-border spinner-border-sm mt-1" aria-hidden="true" data-pending-spinner></span>
                </c:when>
                <c:when test="${n.state() == 'not-announced'}"><i class="bi bi-hourglass-split" aria-hidden="true"></i></c:when>
                <c:otherwise><i class="bi bi-exclamation-triangle-fill" aria-hidden="true"></i></c:otherwise>
              </c:choose>
              <div class="ef-year-state-text">
                <strong>${n.year()}년 <span ${n.state() == 'pending' ? 'data-pending-text' : ''}><c:out value="${n.text()}"/></span></strong>
                <div class="ef-notice-certs"><c:out value="${n.certNames()}"/></div>
                <c:if test="${not empty n.detail()}"><div><c:out value="${n.detail()}"/></div></c:if>
              </div>
              <c:if test="${not empty n.jmCd() and (n.state() == 'failed' or n.state() == 'stale')}">
                <a class="btn btn-sm btn-outline-primary ef-retry" href="${ctx}/certs/${n.jmCd()}">일정표 보기</a>
              </c:if>
            </li>
          </c:forEach>
        </ul>
      </c:if>

      <section aria-labelledby="matches-title">
        <div class="ef-section-head">
          <h2 id="matches-title">겹치는 시험</h2>
          <c:if test="${not empty home.matches()}"><span class="ef-count">${home.matches().size()}개 · 원서접수가 급한 순서</span></c:if>
        </div>

        <c:choose>
          <c:when test="${empty home.matches() and empty home.closedMatches()}">
            <div class="ef-card ef-empty">
              <div class="ef-empty-icon"><i class="bi bi-calendar-x" aria-hidden="true"></i></div>
              <h3>이 기간과 겹치는 시험이 없습니다</h3>
              <p>
                받아 둔 일정에서 찾은 결과입니다.
                <c:if test="${not empty home.notices()}">위 알림에 적힌 해의 일정은 들어 있지 않습니다.</c:if>
              </p>
              <dl class="ef-checked">
                <dt>확인한 자격증</dt>
                <dd><c:forEach var="name" items="${home.certNames()}" varStatus="st"><c:out value="${name}"/>${st.last ? '' : ', '}</c:forEach></dd>
                <dt>확인한 기간</dt>
                <dd><c:forEach var="span" items="${home.spanTexts()}"><span class="d-block"><c:out value="${span}"/></span></c:forEach></dd>
              </dl>
              <p>다른 자격증을 담거나 비는 기간을 늘려 보세요.</p>
              <div class="d-flex flex-wrap justify-content-center gap-2">
                <a class="btn btn-outline-primary btn-sm" href="${ctx}/certs">자격증 담기</a>
                <a class="btn btn-outline-primary btn-sm" href="${ctx}/periods">비는 기간 고치기</a>
              </div>
            </div>
          </c:when>
          <c:when test="${empty home.matches()}">
            <p class="ef-hint">원서접수가 남은 시험은 없습니다. 접수가 끝난 시험만 아래에 있습니다.</p>
          </c:when>
          <c:otherwise>
            <c:set var="cards" value="${home.matches()}"/>
            <%@ include file="/WEB-INF/views/common/match-list.jspf" %>
          </c:otherwise>
        </c:choose>

        <c:if test="${not empty home.closedMatches()}">
          <details class="ef-closed">
            <summary>접수가 끝난 시험 ${home.closedMatches().size()}개</summary>
            <p class="ef-hint">원서접수 기간이 지난 시험입니다. 빈자리 추가접수가 열리는지는 큐넷에서 확인하세요.</p>
            <c:set var="cards" value="${home.closedMatches()}"/>
            <%@ include file="/WEB-INF/views/common/match-list.jspf" %>
          </details>
        </c:if>
      </section>
    </div>

    <div class="ef-hint mt-4 mb-0">
      <p class="mb-1">순서: 접수 중 → 접수 예정 → 접수일 미정. 같은 상태끼리는 마감일이나 시작일이 가까운 것이 먼저입니다.</p>
      <p class="mb-1">이미 지난 날은 겹친 날 수에 넣지 않습니다. 비는 기간이 붙어 있거나 겹치면 하나로 합쳐서 봅니다.</p>
      <p class="mb-0">날짜는 공공데이터포털 자료입니다. 정확한 날짜와 장소는 <a href="https://www.q-net.or.kr/" target="_blank" rel="noopener noreferrer">큐넷</a>에서 확인하세요.</p>
    </div>
  </c:otherwise>
</c:choose>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
