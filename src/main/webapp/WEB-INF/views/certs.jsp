<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<c:set var="pageTitle" value="자격증"/>
<c:set var="activeNav" value="certs"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- CertsServlet이 넘기는 값: goals(List<Cert>), dbError(문장), queryMax, goalMax,
     addedCert(방금 담은 자격증. 없으면 null)
     검색 결과는 app.js가 GET /api/certs?q= 로 받아 아래 template으로 그린다.
     담기·빼기는 app.js가 REST API를 부르고, 성공하면 ?q=검색어&added=종목코드 로 이 화면을 다시 읽는다. --%>

<div class="ef-page-head">
  <h1>자격증</h1>
  <p>시험 일정을 보고 싶은 자격증을 찾아 담으세요. 담은 자격증의 시험 중 비는 기간과 겹치는 것을 찾을 때 씁니다.</p>
</div>

<c:if test="${not empty dbError}">
  <div class="alert alert-danger d-flex gap-2 align-items-start" role="alert">
    <i class="bi bi-exclamation-octagon-fill mt-1" aria-hidden="true"></i>
    <div>
      <strong>자격증 목록을 불러오지 못했습니다.</strong>
      <div><c:out value="${dbError}"/></div>
    </div>
  </div>
</c:if>

<c:if test="${not empty addedCert}">
  <div class="alert alert-success py-2 small" role="status">
    <i class="bi bi-check-circle" aria-hidden="true"></i>
    담았습니다: <strong><c:out value="${addedCert.name()}"/></strong>
    · <a href="${ctx}/certs/${addedCert.jmCd()}">시험 일정 보기</a>
  </div>
</c:if>

<div class="row g-4">
  <div class="col-lg-7">
    <section class="ef-card" aria-labelledby="search-title">
      <h2 id="search-title" class="ef-card-title"><i class="bi bi-search" aria-hidden="true"></i>자격증 찾기</h2>
      <form data-cert-search data-api="${ctx}/api/certs" role="search" novalidate>
        <label for="cert-q" class="visually-hidden">자격증 이름</label>
        <div class="input-group">
          <input type="search" id="cert-q" name="q" class="form-control" maxlength="${queryMax}"
                 value="${fn:escapeXml(param.q)}" placeholder="예: 정보처리, 공인중개사" autocomplete="off">
          <button type="submit" class="btn btn-primary ef-search-btn">찾기</button>
        </div>
      </form>

      <c:if test="${goals.size() >= goalMax}">
        <div class="alert alert-warning py-2 small mt-3 mb-0" role="note">
          자격증을 ${goalMax}개 모두 담았습니다. 더 담으려면 담은 목록에서 하나를 빼 주세요.
        </div>
      </c:if>

      <div class="ef-search-status" aria-live="polite">
        <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-search-spinner></span>
        <span data-search-message>자격증 이름의 일부를 적고 찾기를 누르세요. 띄어쓰기는 상관없습니다.</span>
      </div>
      <div class="alert alert-danger py-2 small d-none mb-0" role="alert" data-search-error></div>

      <div class="ef-search-empty d-none" data-search-empty>
        <i class="bi bi-search" aria-hidden="true"></i>
        <p class="ef-search-empty-title" data-search-empty-text></p>
        <p>이름의 일부만 적어 보세요. 예: 정보처리기사 → 정보처리</p>
      </div>

      <ul class="ef-cert-list" data-cert-results data-goal-api="${ctx}/api/goals"></ul>

      <template id="cert-hit-template">
        <li class="ef-cert">
          <div class="ef-cert-main">
            <div class="ef-cert-name" data-name></div>
            <div class="ef-cert-meta" data-meta></div>
          </div>
          <button type="button" class="btn btn-sm btn-outline-primary ef-cert-action" data-add>
            <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
            <span data-label>담기</span>
          </button>
          <span class="ef-added-badge d-none" data-added-badge><i class="bi bi-check2" aria-hidden="true"></i>담음</span>
        </li>
      </template>
    </section>
  </div>

  <div class="col-lg-5">
    <section aria-labelledby="goals-title">
      <div class="ef-section-head">
        <h2 id="goals-title">담은 자격증</h2>
        <c:if test="${empty dbError}"><span class="ef-count">${goals.size()}개 · ${goalMax}개까지</span></c:if>
      </div>

      <div class="alert alert-danger py-2 small d-none" role="alert" data-goal-error></div>

      <c:choose>
        <c:when test="${not empty dbError}">
          <p class="ef-count">위 문제를 고친 뒤 이 화면을 새로고침하면 목록이 보입니다.</p>
        </c:when>
        <c:when test="${empty goals}">
          <div class="ef-card ef-empty">
            <div class="ef-empty-icon"><i class="bi bi-bookmark-plus" aria-hidden="true"></i></div>
            <h3>아직 담은 자격증이 없습니다</h3>
            <p>왼쪽(휴대폰에서는 위쪽)에서 자격증을 찾아 담아 보세요.</p>
          </div>
        </c:when>
        <c:otherwise>
          <ul class="ef-goal-list" data-goal-list data-api="${ctx}/api/goals">
            <c:forEach var="g" items="${goals}">
              <li class="ef-goal ${g.jmCd() == addedCert.jmCd() ? 'ef-goal-new' : ''}">
                <div class="ef-cert-main">
                  <div class="ef-cert-name">
                    <a class="ef-goal-link" href="${ctx}/certs/${g.jmCd()}"><c:out value="${g.name()}"/><i class="bi bi-chevron-right" aria-hidden="true"></i></a>
                  </div>
                  <div class="ef-cert-meta">${g.qualificationName()}<c:if test="${not empty g.field()}"> · <c:out value="${g.field()}"/></c:if></div>
                </div>
                <button type="button" class="btn btn-sm btn-outline-secondary ef-cert-action" data-remove="${g.jmCd()}"
                        aria-label="<c:out value='${g.name()}'/> 빼기">
                  <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
                  <span data-label>빼기</span>
                </button>
              </li>
            </c:forEach>
          </ul>
          <p class="ef-hint mt-3 mb-0">이름을 누르면 시험 일정을 볼 수 있습니다. 다음으로 <a href="${ctx}/periods">비는 기간</a>을 넣어 두세요.</p>
        </c:otherwise>
      </c:choose>
    </section>
  </div>
</div>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
