<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<c:set var="pageTitle" value="시험 찾기"/>
<c:set var="activeNav" value="certs"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- CertsServlet이 넘기는 값: catalog(CertService.Listing), goals(List<Cert>), savedPeriods(끝나지 않은 비는 기간, List<PeriodView>),
     finder(기간을 골랐을 때의 FinderView. 고르지 않았으면 null), finderSaved(고른 기간이 이미 저장되어 있나),
     dbError·filterError(문장. 조건이 틀렸으면 기간을 빼거나 모든 자격증을 보여 준다), today·periodMin(yyyy-MM-dd), queryMax, goalMax,
     addedCert(방금 담은 자격증. 없으면 null), openGroup(방금 담은 자격증의 큰 분야. 그 묶음을 펼쳐 둠),
     periodNote(담을 때 기간도 저장했으면 saved, 저장하지 못했으면 failed)
     조건(from, to, group, q)은 주소로 보낸다. 달력(data-range-calendar)은 app.js가 그리고, 끝나는 날까지 고르면 바로 찾는다.
     담기·빼기는 app.js가 REST API를 부르고, 성공하면 같은 조건에 &added=종목코드 를 붙여 이 화면을 다시 읽는다.
     기간을 고른 채 담으면 app.js가 그 기간도 POST /api/periods로 저장한다(이미 있으면 넘어감). --%>

<div class="ef-page-head">
  <h1>시험 찾기</h1>
  <p>비는 기간을 고르면 그 기간에 시험이 있는 자격증만 보여 줍니다. 분야와 이름으로 좁히고, 마음에 드는 자격증을 담아 두세요.</p>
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
    <c:if test="${periodNote == 'saved'}">
      · 이 기간도 <a href="${ctx}/periods">비는 기간</a>에 저장했습니다 (이름: <c:out value="${finder.savedName()}"/> · 비는 기간 화면에서 고칠 수 있음)
    </c:if>
  </div>
</c:if>
<c:if test="${periodNote == 'failed'}">
  <div class="alert alert-warning py-2 small" role="alert">
    고른 기간은 저장하지 못했습니다. <a href="${ctx}/periods">비는 기간</a> 화면에서 넣어 주세요.
  </div>
</c:if>

<div class="row g-4">
  <div class="col-lg-7">
    <section class="ef-card" aria-labelledby="search-title">
      <h2 id="search-title" class="ef-card-title"><i class="bi bi-search" aria-hidden="true"></i>조건</h2>
      <%-- 달력이 펼쳐져 있으면 폼 아래는 화면 밖이므로 조건이 틀렸다는 알림은 폼 위에 둔다 --%>
      <c:if test="${not empty filterError}">
        <div class="alert alert-warning py-2 small" role="alert"><c:out value="${filterError}"/></div>
      </c:if>
      <%-- novalidate: 이미 시작한 기간처럼 입력칸의 min과 맞지 않는 값도 서버가 검사해 까닭을 알려 준다 --%>
      <form action="${ctx}/certs" method="get" role="search" data-cert-filter data-today="${today}" novalidate>
        <fieldset class="ef-filter-period">
          <legend class="ef-filter-label">비는 기간</legend>
          <c:if test="${not empty savedPeriods}">
            <div class="ef-period-chips" aria-label="넣어 둔 기간으로 찾기">
              <c:forEach var="p" items="${savedPeriods}">
                <c:url var="chipUrl" value="/certs">
                  <c:param name="from" value="${p.startDate()}"/>
                  <c:param name="to" value="${p.endDate()}"/>
                  <c:if test="${not empty catalog.group()}"><c:param name="group" value="${catalog.group()}"/></c:if>
                  <c:if test="${not empty catalog.query()}"><c:param name="q" value="${param.q}"/></c:if>
                </c:url>
                <c:set var="chipActive" value="${not empty finder and finder.from() == p.startDate().toString() and finder.to() == p.endDate().toString()}"/>
                <a class="ef-chip ${chipActive ? 'ef-chip-active' : ''}" href="${chipUrl}" ${chipActive ? 'aria-current="true"' : ''}
                   data-saved-period data-start="${p.startDate()}" data-end="${p.endDate()}" data-name="<c:out value='${p.name()}'/>">
                  <span class="ef-chip-name"><c:out value="${p.name()}"/></span>
                  <span class="ef-chip-range">${p.rangeText()}</span>
                </a>
              </c:forEach>
            </div>
          </c:if>

          <c:if test="${not empty finder}">
            <c:url var="clearPeriodUrl" value="/certs">
              <c:if test="${not empty catalog.group()}"><c:param name="group" value="${catalog.group()}"/></c:if>
              <c:if test="${not empty catalog.query()}"><c:param name="q" value="${param.q}"/></c:if>
            </c:url>
            <div class="ef-period-chosen">
              <i class="bi bi-calendar-range" aria-hidden="true"></i>
              <span><strong>${finder.rangeText()}</strong> · ${finder.daysText()}</span>
              <a href="${clearPeriodUrl}" class="ef-filter-reset">기간 지우기</a>
            </div>
          </c:if>

          <%-- 기간을 고르기 전에는 달력을 펼쳐 두고, 고른 뒤에는 접어서 결과가 위에 보이게 한다 --%>
          <details class="ef-period-picker" ${empty finder ? 'open' : ''}>
            <summary>${empty finder ? '달력에서 고르기' : '달력에서 다른 기간 고르기'}</summary>
            <div class="ef-period-picker-body">
              <div data-range-calendar></div>
              <div class="row g-2 mt-1">
                <div class="col-6">
                  <label for="find-from" class="form-label ef-filter-label">시작하는 날</label>
                  <input type="date" id="find-from" name="from" class="form-control" min="${periodMin}" value="${empty finder ? fn:escapeXml(param.from) : finder.from()}">
                </div>
                <div class="col-6">
                  <label for="find-to" class="form-label ef-filter-label">끝나는 날</label>
                  <input type="date" id="find-to" name="to" class="form-control" min="${periodMin}" value="${empty finder ? fn:escapeXml(param.to) : finder.to()}">
                </div>
              </div>
            </div>
          </details>
        </fieldset>

        <div class="row g-2 mt-1">
          <div class="col-sm-5">
            <label for="cert-group" class="form-label ef-filter-label">분야</label>
            <select id="cert-group" name="group" class="form-select">
              <option value="">모든 분야</option>
              <c:forEach var="name" items="${catalog.groupNames()}">
                <option value="${fn:escapeXml(name)}" ${name == catalog.group() ? 'selected' : ''}><c:out value="${name}"/></option>
              </c:forEach>
            </select>
          </div>
          <div class="col-sm-7">
            <label for="cert-q" class="form-label ef-filter-label">이름</label>
            <div class="input-group">
              <input type="search" id="cert-q" name="q" class="form-control" maxlength="${queryMax}"
                     value="${fn:escapeXml(param.q)}" placeholder="예: 정보처리, 공인중개사" autocomplete="off">
              <button type="submit" class="btn btn-primary ef-search-btn">찾기</button>
            </div>
          </div>
        </div>
        <div class="alert alert-danger py-2 small mt-3 mb-0 d-none" role="alert" data-filter-error></div>
      </form>

      <c:if test="${goals.size() >= goalMax}">
        <div class="alert alert-warning py-2 small mt-3 mb-0" role="note">
          자격증을 ${goalMax}개 모두 담았습니다. 더 담으려면 담은 목록에서 하나를 빼 주세요.
        </div>
      </c:if>

      <c:if test="${not empty catalog}">
        <div class="ef-search-status" role="status">
          <c:choose>
            <c:when test="${catalog.periodChosen()}">
              <span>이 기간에 시험이 있는 자격증 ${catalog.count()}개<c:if test="${catalog.count() > 0 and not catalog.expandAll()}"> · 분야 이름을 누르면 펼쳐집니다.</c:if></span>
              <a href="${ctx}/certs" class="ef-filter-reset">조건 지우기</a>
            </c:when>
            <c:when test="${catalog.filtered()}">
              <span>찾은 자격증 ${catalog.count()}개</span>
              <a href="${ctx}/certs" class="ef-filter-reset">조건 지우기</a>
            </c:when>
            <c:otherwise>
              <span>모든 자격증 ${catalog.count()}개 · 분야 이름을 누르면 펼쳐집니다.</span>
            </c:otherwise>
          </c:choose>
        </div>

        <c:if test="${not empty finder}">
          <c:if test="${not empty finder.basisText()}"><p class="ef-finder-basis"><c:out value="${finder.basisText()}"/></p></c:if>
          <c:if test="${not empty finder.notices()}">
            <ul class="ef-finder-notices" aria-label="결과에서 빠졌을 수 있는 시험">
              <c:forEach var="n" items="${finder.notices()}">
                <li><i class="bi bi-info-circle" aria-hidden="true"></i><span><c:out value="${n}"/></span></li>
              </c:forEach>
            </ul>
          </c:if>
        </c:if>

        <c:choose>
          <c:when test="${catalog.count() == 0}">
            <div class="ef-search-empty">
              <i class="bi bi-search" aria-hidden="true"></i>
              <c:choose>
                <c:when test="${catalog.periodChosen()}">
                  <p class="ef-search-empty-title">이 기간에 시험이 있고 아직 원서를 낼 수 있는 자격증이 없습니다</p>
                  <p>기간을 늘리거나<c:if test="${catalog.filtered()}"> 분야·이름 조건을 지우고</c:if> 다시 찾아 보세요.</p>
                  <c:if test="${not empty finder.closed()}"><p>접수가 끝난 시험은 아래에 모아 두었습니다.</p></c:if>
                </c:when>
                <c:otherwise>
                  <p class="ef-search-empty-title">
                    <c:choose>
                      <c:when test="${not empty catalog.group()}"><c:out value="${catalog.group()}"/> 분야에는 ‘<c:out value="${param.q}"/>’에 맞는 자격증이 없습니다.</c:when>
                      <c:otherwise>‘<c:out value="${param.q}"/>’에 맞는 자격증이 없습니다.</c:otherwise>
                    </c:choose>
                  </p>
                  <p>이름의 일부만 적어 보세요. 예: 정보처리기사 → 정보처리</p>
                  <c:if test="${not empty catalog.group()}">
                    <p><a href="<c:url value='/certs'><c:param name='q' value='${param.q}'/></c:url>">모든 분야에서 찾기</a></p>
                  </c:if>
                </c:otherwise>
              </c:choose>
            </div>
          </c:when>
          <c:otherwise>
            <%-- 기간을 고르지 않았으면 data-period-from이 비어 있고, app.js는 기간을 저장하지 않는다 --%>
            <div class="ef-catalog" data-cert-catalog data-goal-api="${ctx}/api/goals" data-cert-api="${ctx}/api/certs"
                 data-period-api="${ctx}/api/periods" data-period-from="${finder.from()}" data-period-to="${finder.to()}"
                 data-period-name="<c:out value='${finder.savedName()}'/>" data-period-saved="${finderSaved}">
              <c:forEach var="g" items="${catalog.groups()}">
                <details class="ef-group" ${catalog.expandAll() or g.name() == openGroup ? 'open' : ''}>
                  <summary class="ef-group-head">
                    <span class="ef-group-name"><c:out value="${g.name()}"/></span>
                    <span class="ef-group-count">${g.count()}종목</span>
                    <i class="bi bi-chevron-down ef-group-chevron" aria-hidden="true"></i>
                  </summary>
                  <div class="ef-group-body">
                    <c:forEach var="s" items="${g.subGroups()}">
                      <c:if test="${g.showsSubTitles()}">
                        <h3 class="ef-subgroup-title"><c:out value="${s.name()}"/> <span>${s.items().size()}</span></h3>
                      </c:if>
                      <ul class="ef-cert-list">
                        <c:forEach var="item" items="${s.items()}">
                          <c:set var="cert" value="${item.cert()}"/>
                          <c:set var="justAdded" value="${cert.jmCd() == addedCert.jmCd()}"/>
                          <li class="ef-cert ${justAdded ? 'ef-cert-new' : ''}">
                            <div class="ef-cert-main">
                              <%-- 등급(grade)은 쓰지 않는다. 이름과 맞지 않는 값이 있다(예: 사회조사분석사2급이 "기사", PLAN.md 7.2).
                                   분야는 묶음 제목이 보여 준다. 기간을 골랐으면 이름에서 일정표로 갈 수 있다. --%>
                              <c:choose>
                                <c:when test="${not empty finder}">
                                  <div class="ef-cert-name"><a class="ef-goal-link" href="${ctx}/certs/${cert.jmCd()}"><c:out value="${cert.name()}"/><i class="bi bi-chevron-right" aria-hidden="true"></i></a></div>
                                  <ul class="ef-exam-lines">
                                    <c:forEach var="line" items="${finder.lines()[cert.jmCd()]}">
                                      <li class="ef-exam-line">
                                        <span class="ef-exam-what"><strong><c:out value="${line.title()}"/></strong> <span class="text-nowrap">${line.examText()}</span></span>
                                        <span class="ef-overlap ef-overlap-${line.overlap()}">${line.overlapText()}</span>
                                        <span class="ef-badge ef-badge-${line.status()}">${line.statusText()}</span>
                                      </li>
                                    </c:forEach>
                                  </ul>
                                </c:when>
                                <c:otherwise>
                                  <div class="ef-cert-name"><c:out value="${cert.name()}"/></div>
                                </c:otherwise>
                              </c:choose>
                            </div>
                            <c:choose>
                              <c:when test="${item.added()}">
                                <div class="ef-cert-side">
                                  <c:if test="${justAdded and empty finder}"><a href="${ctx}/certs/${cert.jmCd()}" class="ef-cert-link">일정 보기</a></c:if>
                                  <span class="ef-added-badge"><i class="bi bi-check2" aria-hidden="true"></i>담음</span>
                                </div>
                              </c:when>
                              <c:otherwise>
                                <button type="button" class="btn btn-sm btn-outline-primary ef-cert-action" data-add="${cert.jmCd()}"
                                        aria-label="<c:out value='${cert.name()}'/> 담기">
                                  <span class="spinner-border spinner-border-sm d-none" aria-hidden="true" data-spinner></span>
                                  <span data-label>담기</span>
                                </button>
                              </c:otherwise>
                            </c:choose>
                          </li>
                        </c:forEach>
                      </ul>
                    </c:forEach>
                  </div>
                </details>
              </c:forEach>
            </div>
          </c:otherwise>
        </c:choose>

        <c:if test="${not empty finder.closed()}">
          <details class="ef-closed">
            <summary>접수가 끝난 시험 ${finder.closed().size()}개</summary>
            <ul class="ef-closed-list">
              <c:forEach var="cl" items="${finder.closed()}">
                <li>
                  <a href="${ctx}/certs/${cl.jmCd()}"><c:out value="${cl.certName()}"/></a>
                  <span><c:out value="${cl.title()}"/> <span class="text-nowrap">${cl.examText()}</span> · <span class="text-nowrap">${cl.overlapText()}</span></span>
                </li>
              </c:forEach>
            </ul>
          </details>
        </c:if>
        <c:if test="${not empty finder and catalog.count() > 0}">
          <p class="ef-hint mt-3 mb-0">시험 기간 중 며칠에 보는지는 원서를 접수할 때 정해집니다. 자격증 이름을 누르면 일정표를 볼 수 있습니다.</p>
        </c:if>
      </c:if>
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
          <p class="ef-hint mt-3 mb-0">이름을 누르면 시험 일정을 볼 수 있습니다. 담은 자격증의 시험은 <a href="${ctx}/">내 시험</a>에서 넣어 둔 비는 기간과 견주어 모아 봅니다.</p>
        </c:otherwise>
      </c:choose>
    </section>
  </div>
</div>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
