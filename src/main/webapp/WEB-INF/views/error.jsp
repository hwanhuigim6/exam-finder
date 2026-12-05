<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="code" value="${requestScope['jakarta.servlet.error.status_code']}"/>
<c:set var="pageTitle" value="${code == 404 ? '페이지 없음' : '오류'}"/>
<%@ include file="/WEB-INF/views/common/header.jspf" %>
<main id="main" class="container ef-main">
<%-- 없는 주소, 허용되지 않은 방식, 서버 오류 때 보여 준다 (web.xml).
     Tomcat 기본 오류 화면은 서버 버전과 내부 오류를 드러내므로 쓰지 않는다. 예외 내용은 서버 로그에만 남는다. --%>

<div class="row justify-content-center">
  <div class="col-lg-7">
    <div class="ef-card ef-empty">
      <c:choose>
        <c:when test="${code == 404}">
          <div class="ef-empty-icon"><i class="bi bi-signpost-split" aria-hidden="true"></i></div>
          <h1>찾는 페이지가 없습니다</h1>
          <p>주소가 바뀌었거나 잘못 입력되었을 수 있습니다.</p>
        </c:when>
        <c:when test="${code == 405}">
          <div class="ef-empty-icon"><i class="bi bi-hand-index" aria-hidden="true"></i></div>
          <h1>이 주소는 화면의 버튼으로만 쓸 수 있습니다</h1>
          <p>주소창에 직접 넣지 말고 화면에서 다시 시도해 주세요.</p>
        </c:when>
        <c:otherwise>
          <div class="ef-empty-icon"><i class="bi bi-cone-striped" aria-hidden="true"></i></div>
          <h1>잠시 문제가 생겼습니다</h1>
          <p>잠시 후 다시 시도해 주세요.</p>
        </c:otherwise>
      </c:choose>
      <a class="btn btn-primary px-4" href="${ctx}/"><i class="bi bi-house" aria-hidden="true"></i> 첫 화면으로</a>
    </div>
  </div>
</div>

</main>
<%@ include file="/WEB-INF/views/common/footer.jspf" %>
