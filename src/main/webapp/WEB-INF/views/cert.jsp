<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="${empty cert ? '자격증 일정' : cert.name()}"/>
<c:set var="activeNav" value="certs"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- CertServlet이 넘기는 값: cert(Cert), years(List<ScheduleYearView>), timelines(List<YearTimeline>, years와 같은 순서),
     needsRefresh, keyConfigured, dbError(문장)
     needsRefresh이면 app.js가 POST /api/certs/{종목코드}/refresh 를 부르고, 끝나면(200·502) 이 화면을 다시 읽는다.
     [다시 시도]는 같은 주소에 {"retry": true}를 보낸다. --%>

<a class="ef-back" href="${ctx}/certs"><i class="bi bi-chevron-left" aria-hidden="true"></i>시험 찾기</a>

<c:choose>
  <c:when test="${not empty dbError}">
    <div class="ef-page-head">
      <h1>자격증 일정</h1>
    </div>
    <div class="alert alert-danger d-flex gap-2 align-items-start" role="alert">
      <i class="bi bi-exclamation-octagon-fill mt-1" aria-hidden="true"></i>
      <div>
        <strong>일정을 불러오지 못했습니다.</strong>
        <div><c:out value="${dbError}"/></div>
      </div>
    </div>
  </c:when>
  <c:otherwise>
    <div class="ef-page-head">
      <h1><c:out value="${cert.name()}"/></h1>
      <p>${cert.qualificationName()}<c:if test="${not empty cert.field()}"> · <c:out value="${cert.field()}"/></c:if></p>
    </div>

    <c:if test="${not keyConfigured}">
      <div class="alert alert-secondary d-flex gap-2 align-items-start small" role="note">
        <i class="bi bi-info-circle mt-1" aria-hidden="true"></i>
        <div>이 서버에는 공공데이터포털 인증키가 설정되지 않아 새 일정을 받지 않습니다. 저장되어 있는 일정만 보여 줍니다.</div>
      </div>
    </c:if>

    <div data-cert-schedule data-refresh-api="${ctx}/api/certs/${cert.jmCd()}/refresh" data-needs-refresh="${needsRefresh}">
      <div class="ef-refresh-status" aria-live="polite" data-refresh-status><c:if test="${needsRefresh}">
        <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>
        <span>새 일정이 있는지 확인하는 중…</span>
      </c:if></div>
      <div class="alert alert-danger py-2 small d-none" role="alert" data-refresh-error></div>

      <c:forEach var="y" items="${years}" varStatus="st">
        <c:set var="tl" value="${timelines[st.index]}"/>
        <section class="ef-year" aria-labelledby="year-${y.year()}">
          <div class="ef-section-head">
            <h2 id="year-${y.year()}">${y.year()}년</h2>
            <c:if test="${y.state() == 'ok'}"><span class="ef-count"><c:out value="${y.detail()}"/></span></c:if>
          </div>

          <c:if test="${not empty y.headline()}">
            <div class="ef-year-state ef-year-${y.state()}">
              <c:choose>
                <c:when test="${y.state() == 'pending'}">
                  <span class="spinner-border spinner-border-sm mt-1" aria-hidden="true" data-pending-spinner></span>
                </c:when>
                <c:when test="${y.state() == 'not-announced'}"><i class="bi bi-hourglass-split" aria-hidden="true"></i></c:when>
                <c:otherwise><i class="bi bi-exclamation-triangle-fill" aria-hidden="true"></i></c:otherwise>
              </c:choose>
              <div class="ef-year-state-text">
                <strong ${y.state() == 'pending' ? 'data-pending-text' : ''}><c:out value="${y.headline()}"/></strong>
                <c:if test="${not empty y.detail()}"><div><c:out value="${y.detail()}"/></div></c:if>
                <c:if test="${not empty y.problem()}"><div><c:out value="${y.problem()}"/></div></c:if>
              </div>
              <c:if test="${y.canRetry()}">
                <button type="button" class="btn btn-sm btn-outline-primary ef-retry" data-retry>
                  <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
                  <span data-label>다시 시도</span>
                </button>
              </c:if>
            </div>
          </c:if>

          <c:if test="${not empty y.stages()}">
            <%-- 한 줄 일정표. 위치(%)는 YearTimeline이 계산했다. 아래 목록과 같은 내용이라 화면 읽기 프로그램에는 숨긴다. --%>
            <figure class="ef-tl ${tl.compact() ? 'ef-tl-compact' : ''}" aria-hidden="true">
              <div class="ef-tl-area">
                <div class="ef-tl-months">
                  <c:forEach var="m" items="${tl.months()}">
                    <span class="ef-tl-month" style="left:${m.left()}%">${m.number()}<span class="ef-tl-unit">월</span></span>
                  </c:forEach>
                </div>
                <div class="ef-tl-rows">
                  <c:forEach var="m" items="${tl.months()}"><span class="ef-tl-grid" style="left:${m.left()}%"></span></c:forEach>
                  <c:forEach var="f" items="${tl.freeBars()}"><span class="ef-tl-free" style="left:${f.left()}%;width:${f.width()}%"></span></c:forEach>
                  <c:if test="${not empty tl.todayLeft()}"><span class="ef-tl-today" style="left:${tl.todayLeft()}%"></span></c:if>
                  <c:forEach var="r" items="${tl.rows()}">
                    <div class="ef-tl-row ${r.ended() ? 'ef-tl-ended' : ''}" title="<c:out value='${r.label()}'/>">
                      <span class="ef-tl-label"><c:out value="${r.label()}"/></span>
                      <c:forEach var="b" items="${r.registrations()}"><span class="ef-tl-bar ef-tl-reg" style="left:${b.left()}%;width:${b.width()}%"></span></c:forEach>
                      <c:if test="${not empty r.exam()}"><span class="ef-tl-bar ef-tl-exam" style="left:${r.exam().left()}%;width:${r.exam().width()}%"></span></c:if>
                      <c:if test="${not empty r.announceLeft()}"><span class="ef-tl-dot" style="left:${r.announceLeft()}%"></span></c:if>
                    </div>
                  </c:forEach>
                </div>
              </div>
              <figcaption class="ef-tl-legend">
                <span><span class="ef-tl-key ef-tl-reg"></span>원서접수</span>
                <span><span class="ef-tl-key ef-tl-exam"></span>시험</span>
                <span><span class="ef-tl-key ef-tl-key-dot"></span>발표</span>
                <c:if test="${not empty tl.freeBars()}"><span><span class="ef-tl-key ef-tl-key-free"></span>내 비는 기간</span></c:if>
                <c:if test="${not empty tl.todayLeft()}"><span><span class="ef-tl-key ef-tl-key-today"></span>오늘</span></c:if>
                <span class="ef-tl-order">한 줄이 한 회차이고, 아래 목록과 같은 순서입니다.</span>
              </figcaption>
            </figure>

            <ol class="ef-stage-list">
              <c:forEach var="s" items="${y.stages()}">
                <li class="ef-stage ${s.ended() ? 'ef-stage-ended' : ''}">
                  <div class="ef-stage-head">
                    <span class="ef-stage-title"><c:out value="${s.title()}"/></span>
                    <c:if test="${s.ended()}"><span class="ef-badge ef-badge-ended">끝남</span></c:if>
                  </div>
                  <%-- dt·dd를 div로 묶으면 Eclipse 검사기가 경고를 내므로 묶지 않고, 배치는 app.css의 grid로 한다. --%>
                  <dl class="ef-stage-dates">
                    <dt>원서접수</dt>
                    <dd>
                      <c:forEach var="r" items="${s.registrationTexts()}"><span class="d-block"><c:out value="${r}"/></span></c:forEach>
                      <c:if test="${not empty s.registrationNote()}"><span class="ef-date-note"><c:out value="${s.registrationNote()}"/></span></c:if>
                    </dd>
                    <dt>시험</dt>
                    <dd><c:out value="${s.examText()}"/></dd>
                    <dt>발표</dt>
                    <dd>
                      <c:out value="${s.announceText()}"/>
                      <c:if test="${not empty s.announceNote()}"><span class="ef-date-note"><c:out value="${s.announceNote()}"/></span></c:if>
                    </dd>
                  </dl>
                  <c:if test="${s.practical()}">
                    <p class="ef-stage-note"><i class="bi bi-info-circle" aria-hidden="true"></i> 실기는 종목에 따라 이 기간 중 하루만 시행됩니다.</p>
                  </c:if>
                </li>
              </c:forEach>
            </ol>
          </c:if>
        </section>
      </c:forEach>
    </div>

    <div class="ef-hint mt-4 mb-0">
      <p class="mb-1">시험 기간이 여러 날이면 그중 며칠에 보는지는 원서를 접수할 때 정해집니다.</p>
      <p class="mb-1">공공데이터포털 일정은 정기 접수와 빈자리 추가접수를 한 기간으로 주는 경우가 있습니다. 그 사이에는 접수할 수 없는 날이 있습니다.</p>
      <p class="mb-0">정확한 날짜와 장소는 <a href="https://www.q-net.or.kr/" target="_blank" rel="noopener noreferrer">큐넷</a>에서 확인하세요.</p>
    </div>
  </c:otherwise>
</c:choose>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
