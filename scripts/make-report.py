"""
구현보고서 초안 만들기 (PLAN.md 13장 7-2).

docs/보고서 양식.docx의 목차, 질문, 표를 그대로 두고, 안내 문구와 [... 캡처] 자리를
docs/report/의 그림과 실제 응답, src/의 코드로 채워 dist/구현보고서.docx를 만든다.
사용자가 직접 써야 하는 곳(학번, 소감, 직접 쓴 프롬프트 등)은 노란 칸 【직접 작성: …】으로 남긴다.

실행:  mvn package 로 테스트 결과(target/surefire-reports)를 만든 뒤
       python scripts/make-report.py

- 표준 라이브러리만 쓴다. 이 PC에 python-docx가 없어서 docx(zip 안의 XML)를 문자열로 직접 고친다.
- 표지의 학번·이름·GitHub 주소는 docs/report/student.local.json에서 읽는다. 개인정보라 저장소에 올리지 않으며
  (.gitignore), 파일이 없으면 그 칸을 노란 칸으로 남긴다.
- 결과에는 학번과 이름이 들어가므로 dist/에 두고 저장소에 올리지 않는다 (.gitignore).
- 코드 조각은 실행할 때 src/에서 다시 읽는다. 코드를 고치면 이 스크립트만 다시 실행하면 된다.
"""
import json
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile
import zlib
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TEMPLATE = ROOT / 'docs' / '보고서 양식.docx'
REPORT_DIR = ROOT / 'docs' / 'report'
SRC = ROOT / 'src' / 'main' / 'java' / 'com' / 'examfinder'
SQL_FILE = ROOT / 'sql' / 'exam_finder.sql'
SUREFIRE = ROOT / 'target' / 'surefire-reports'
SAMPLES = ROOT / 'src' / 'test' / 'resources' / 'samples'
OUT = ROOT / 'dist' / '구현보고서.docx'
STUDENT_FILE = REPORT_DIR / 'student.local.json'  # {"student": "학번 / 이름", "github": "주소"}

# 양식: Letter 용지, 여백 0.5인치 → 본문 폭 7.5인치. 그림은 캡션과 함께 한 쪽에 들어가도록 높이를 제한한다.
EMU_PER_INCH = 914400
MAX_IMAGE_HEIGHT_IN = 8.3

# 화면 그림에서 위쪽 몇 줄(2배 해상도 픽셀)까지만 넣을지 (7-4, 12.7). 거의 한 쪽을 차지하던 그림이 앞 쪽 남은 자리에
# 들어가지 못해 아래쪽이 크게 비었다. 모든 화면에 똑같이 붙는 사이트 안내(footer)와 그 위 빈 바탕을 뺀다.
# 숫자는 각 그림에서 footer 윗선 위로 이어진 빈 바탕이 시작하는 줄 + 24줄(여백)이다. 그림을 다시 찍으면 다시 정한다.
# 시험 찾기와 휴대폰 화면은 찍을 때 이미 footer가 없다.
KEEP_TOP_ROWS = {
    'screen-first-visit.png': 1586,  # 1790줄 중. 1562줄부터 빈 바탕, 1600줄이 footer 윗선
    'screen-home.png': 2291,     # 2556줄 중. 2267줄부터 빈 바탕, 2366줄이 footer 윗선
    'screen-periods.png': 2059,  # 2328줄 중. 2035줄부터 빈 바탕, 2138줄이 footer 윗선
    # 자격증 일정표는 세로로 길어 높이 제한에 걸려 글씨가 4.5pt까지 작아졌다. 한 줄 일정표와 회차 카드 세 개(2회 필기까지)만
    # 남기고 폭을 넓힌다. 1609–1620줄이 2회 필기 카드와 2회 실기 카드 사이의 빈 바탕이다.
    'screen-cert.png': 1620,     # 3102줄 중
    # 휴대폰 화면(그림 7-1)은 좁은 화면에서 넘치지 않는 것만 보이면 되므로 위쪽만 둔다. 7.1 글 뒤 남은 자리에 들어가게.
    'screen-home-mobile.png': 1450,     # 2100줄 중. 첫 카드와 둘째 카드 사이(1439–1456줄 빈 바탕)
    'screen-periods-mobile.png': 1400,  # 2100줄 중. 이름 입력칸과 "시작하는 날" 사이의 흰 여백
}

# ── 글자 모양 ─────────────────────────────────────────────

MONO_FONT = '<w:rFonts w:ascii="Consolas" w:hAnsi="Consolas" w:cs="Consolas" w:eastAsia="맑은 고딕"/>'
BODY_SIZE = 22  # 양식의 기본 글자 크기 (11pt)

# 코드 색: Eclipse 기본 색을 따른다 (지난 보고서와 같음)
KEYWORD = ('7F0055', True, False)
STRING = ('2A00FF', False, False)
COMMENT = ('3F7F5F', False, False)
JAVADOC = ('3F5FBF', False, False)
ANNOTATION = ('646464', False, False)
NUMBER = ('B35900', False, False)
FIELD = ('0000C0', False, False)
CONSTANT = ('0000C0', False, True)
LOCAL = ('6A3E3E', False, False)
PLAIN = ('000000', False, False)
PLAIN_BOLD = ('000000', True, False)
GRAY = ('8A939C', False, False)
GRAY_NOTE = ('6F7A85', False, True)
ALERT = ('C00000', True, False)
OK_STATUS = ('14513D', True, False)
JSON_KEY = ('7F0055', False, False)


def esc(text):
    return text.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')


def esc_attr(text):
    return esc(text).replace('"', '&quot;')


def run(text, *, bold=False, italic=False, color=None, size=None, mono=False, highlight=None):
    props = MONO_FONT if mono else ''
    if bold:
        props += '<w:b/><w:bCs/>'
    if italic:
        props += '<w:i/><w:iCs/>'
    if color:
        props += f'<w:color w:val="{color}"/>'
    if size:
        props += f'<w:sz w:val="{size}"/><w:szCs w:val="{size}"/>'
    if highlight:
        props += f'<w:highlight w:val="{highlight}"/>'
    return f'<w:r><w:rPr>{props}</w:rPr><w:t xml:space="preserve">{esc(text)}</w:t></w:r>'


def user_blank(what, size=None):
    """사용자가 직접 써야 하는 칸. 인쇄 전에 모두 채웠는지 찾기 쉽게 노란 바탕의 빨간 글씨로 둔다."""
    return run(f'【직접 작성: {what}】', bold=True, color='C00000', size=size, highlight='yellow')


INLINE = re.compile(r'\*\*(.+?)\*\*|`([^`]+)`|\[\[(.+?)\]\]')


def rich(text, size=None, bold=False):
    """**굵게**, `코드`, [[직접 작성 칸]]을 알아듣는 짧은 표기."""
    out = []
    pos = 0
    for m in INLINE.finditer(text):
        if m.start() > pos:
            out.append(run(text[pos:m.start()], bold=bold, size=size))
        if m.group(1) is not None:
            out.append(rich(m.group(1), size=size, bold=True))
        elif m.group(2) is not None:
            out.append(run(m.group(2), mono=True, bold=bold, size=(size or BODY_SIZE) - 2))
        else:
            out.append(user_blank(m.group(3), size=size))
        pos = m.end()
    if pos < len(text):
        out.append(run(text[pos:], bold=bold, size=size))
    return ''.join(out)


# ── 문단 ─────────────────────────────────────────────────

def para(runs, *, before=0, after=120, line=228, ind='', jc='', keep_next=False):
    ppr = '<w:keepNext/>' if keep_next else ''
    ppr += f'<w:spacing w:before="{before}" w:after="{after}" w:line="{line}" w:lineRule="auto"/>'
    ppr += ind
    if jc:
        ppr += f'<w:jc w:val="{jc}"/>'
    return f'<w:p><w:pPr>{ppr}</w:pPr>{runs}</w:p>'


def p_body(text, keep_next=False):
    return para(rich(text), keep_next=keep_next)


def p_dot(text, indent=0):
    """indent: 글머리 기호 아래에 둘 때 그 글자 위치(720)에 맞춘다."""
    ind = f'<w:ind w:left="{indent}"/>' if indent else ''
    return para(run('· ') + rich(text), after=50, ind=ind)


def p_steps(items):
    return [para(run(f'{n}) ') + rich(text), after=50, ind='<w:ind w:left="1080" w:hanging="270"/>')
            for n, text in enumerate(items, 1)]


def p_quote(text):
    """사용자가 실제로 쓴 프롬프트를 옮길 때. 글머리보다 한 단 들여 쓴다."""
    return para(rich(text), after=60, ind='<w:ind w:left="1080"/>')


def p_prompt(lines):
    """프롬프트 원문을 여러 줄 그대로 옮길 때. 설명 글과 구별되게 한 단 더 들이고 왼쪽에 세로줄을 긋는다."""
    border = '<w:pBdr><w:left w:val="single" w:sz="12" w:space="8" w:color="A0AAB2"/></w:pBdr>'
    out = []
    for n, line in enumerate(lines):
        before = 0 if n == 0 or line.startswith('- ') else 80  # 원문의 빈 줄 대신 문단 사이를 조금 띄운다
        after = 120 if n == len(lines) - 1 else 30  # 원문이 끝난 곳을 다음 설명과 구별한다
        # 줄마다 들여쓰기가 다르면 세로줄이 어긋나므로 모든 줄을 같은 위치에 둔다
        out.append(f'<w:p><w:pPr>{border}<w:spacing w:before="{before}" w:after="{after}" w:line="228" w:lineRule="auto"/>'
                   f'<w:ind w:left="1440"/></w:pPr>{rich(line, size=20)}</w:p>')
    return out


def page_break_before(xml):
    """양식의 문단을 새 쪽에서 시작하게 한다. pPr 안의 정해진 순서(pStyle, keepNext, keepLines 다음)에 넣는다."""
    out, n = re.subn(r'(<w:pPr>(?:<w:pStyle [^>]*/>)?(?:<w:keepNext/>)?(?:<w:keepLines/>)?)', r'\1<w:pageBreakBefore/>',
                     xml, count=1)
    if n != 1:
        raise SystemExit('쪽 나눔을 넣을 문단 속성(w:pPr)을 찾지 못함')
    return out


def p_caption(text):
    return para(run(text, color='4D5A63', size=19), after=200, jc='center')


def p_title(text):
    """코드와 표 위의 제목. 다음 블록과 같은 쪽에 놓이게 keepNext를 준다."""
    return para(run_title(text), before=120, after=60, keep_next=True)


def run_title(text):
    """제목 글자. 안의 `파일 경로`는 고정폭으로 쓴다."""
    out = []
    pos = 0
    for m in re.finditer(r'`([^`]+)`', text):
        out.append(run(text[pos:m.start()], bold=True, color='14513D', size=19))
        out.append(run(m.group(1), bold=True, color='14513D', size=18, mono=True))
        pos = m.end()
    out.append(run(text[pos:], bold=True, color='14513D', size=19))
    return ''.join(out)


def p_spacer():
    """표 바로 뒤에 표가 오면 워드가 두 표를 하나로 붙인다. 그 사이에 넣는 작은 빈 문단."""
    return '<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="200" w:lineRule="exact"/></w:pPr></w:p>'


def p_subhead(text):
    return para(rich(text, bold=True), before=160, after=80, keep_next=True)


# ── 그림 ─────────────────────────────────────────────────

def png_size(data):
    if data[:8] != b'\x89PNG\r\n\x1a\n':
        raise SystemExit('PNG 파일이 아님')
    return struct.unpack('>II', data[16:24])


def png_chunk(kind, body):
    return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))


def png_keep_top(data, rows, name):
    """PNG의 위쪽 rows줄만 남긴다. docs/report/의 원본은 그대로 두고 보고서에 넣는 사본만 자른다.
    PNG의 줄마다 붙는 필터는 윗줄만 참고하므로, 압축을 풀어 앞부분만 다시 압축하면 그림을 다시 그리지 않아도 된다.
    (그래서 위쪽은 이 방법으로 자를 수 없다. 아래쪽만 자른다.)"""
    pos, chunks = 8, []
    while pos < len(data):
        length = struct.unpack('>I', data[pos:pos + 4])[0]
        chunks.append((data[pos + 4:pos + 8], data[pos + 8:pos + 8 + length]))
        pos += 12 + length
    width, height, depth, color, _, _, interlace = struct.unpack('>IIBBBBB', chunks[0][1])
    if depth != 8 or color not in (2, 6) or interlace:
        raise SystemExit(f'{name}: 자를 수 없는 PNG 형식 (8비트 RGB/RGBA, 비월 주사 없음만 됨)')
    if not 0 < rows < height:
        raise SystemExit(f'{name}: 남길 줄 수 {rows}가 그림 높이 {height}를 벗어남. 그림을 다시 찍었으면 자를 위치도 다시 정한다.')
    row_bytes = 1 + width * (3 if color == 2 else 4)  # 앞의 1바이트는 필터 종류
    pixels = zlib.decompress(b''.join(body for kind, body in chunks if kind == b'IDAT'))[:rows * row_bytes]
    others = [png_chunk(kind, body) for kind, body in chunks[1:] if kind not in (b'IDAT', b'IEND')]
    return (data[:8] + png_chunk(b'IHDR', struct.pack('>IIBBBBB', width, rows, depth, color, 0, 0, 0))
            + b''.join(others) + png_chunk(b'IDAT', zlib.compress(pixels, 9)) + png_chunk(b'IEND', b''))


def drawing(rid, pic_id, name, cx, cy, descr):
    # a:blip에 cstate="none"을 붙이면 한워드 2024가 그림을 아주 낮은 해상도로 보여 준다 (12.7 확인). 붙이지 않는다.
    return (
        f'<w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">'
        f'<wp:extent cx="{cx}" cy="{cy}"/><wp:docPr id="{pic_id}" name="{name}" descr="{esc_attr(descr)}"/>'
        '<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">'
        f'<pic:pic><pic:nvPicPr><pic:cNvPr id="{pic_id}" name="{name}"/><pic:cNvPicPr/></pic:nvPicPr>'
        f'<pic:blipFill><a:blip r:embed="{rid}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>'
        f'<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="{cx}" cy="{cy}"/></a:xfrm>'
        '<a:prstGeom prst="rect"><a:avLst/></a:prstGeom>'
        '<a:ln w="6350"><a:solidFill><a:srgbClr val="C9D1D9"/></a:solidFill></a:ln></pic:spPr>'
        '</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>')


class Media:
    """문서에 넣을 그림 파일. word/media/에 넣고 관계(rId)를 붙인다."""

    def __init__(self):
        self.files = []  # (zip 안 경로, 바이트, rId)

    def figure(self, items, caption):
        """items: [(docs/report/의 파일 이름, 폭 인치)]. 둘이면 나란히 둔다.
        파일 이름이 KEEP_TOP_ROWS에 있으면 그 줄 수까지만 넣는다."""
        runs = []
        for k, (name, width_in) in enumerate(items):
            data = (REPORT_DIR / name).read_bytes()
            if name in KEEP_TOP_ROWS:
                data = png_keep_top(data, KEEP_TOP_ROWS[name], name)
            w, h = png_size(data)
            height_in = width_in * h / w
            if height_in > MAX_IMAGE_HEIGHT_IN:
                height_in = MAX_IMAGE_HEIGHT_IN
                width_in = height_in * w / h
            n = len(self.files) + 1
            rid = f'rIdImg{n}'
            self.files.append((f'word/media/report{n}.png', data, rid))
            if k:
                runs.append(run('   '))
            runs.append(drawing(rid, 1000 + n, name, round(width_in * EMU_PER_INCH),
                                round(height_in * EMU_PER_INCH), caption))
        image = ('<w:p><w:pPr><w:keepNext/><w:spacing w:before="80" w:after="80"/><w:jc w:val="center"/></w:pPr>'
                 + ''.join(runs) + '</w:p>')
        return [image, p_caption(caption)]


# ── 표 ───────────────────────────────────────────────────

def borders(color='000000'):
    return ''.join(f'<w:{side} w:color="{color}" w:space="0" w:sz="4" w:val="single"/>'
                   for side in ('top', 'left', 'bottom', 'right'))


def cell_paragraphs(text, size, bold=False):
    return ''.join(para(rich(line, size=size, bold=bold), after=0) for line in text.split('\n'))


def new_table(rows, widths, size=20):
    """양식의 표와 같은 모양(검은 실선, 고정 폭)으로 새 표를 만든다. 첫 줄은 제목 줄."""
    trs = []
    for r, row in enumerate(rows):
        tcs = ''
        for c, text in enumerate(row):
            shade = '<w:shd w:val="clear" w:color="auto" w:fill="F2F4F7"/>' if r == 0 else ''
            tcs += (f'<w:tc><w:tcPr><w:tcW w:w="{widths[c]}" w:type="dxa"/><w:tcBorders>{borders()}</w:tcBorders>'
                    f'{shade}</w:tcPr>{cell_paragraphs(text, size, bold=r == 0)}</w:tc>')
        header = '<w:tblHeader/>' if r == 0 else ''
        trs.append(f'<w:tr><w:trPr><w:cantSplit/>{header}</w:trPr>{tcs}</w:tr>')
    grid = ''.join(f'<w:gridCol w:w="{w}"/>' for w in widths)
    return (f'<w:tbl><w:tblPr><w:tblStyle w:val="Table2"/><w:tblW w:w="{sum(widths)}" w:type="dxa"/>'
            f'<w:jc w:val="center"/><w:tblBorders>{borders()}</w:tblBorders><w:tblLayout w:type="fixed"/>'
            '<w:tblLook w:val="0000"/></w:tblPr>'
            f'<w:tblGrid>{grid}</w:tblGrid>{"".join(trs)}</w:tbl>')


ROW = re.compile(r'<w:tr>.*?</w:tr>', re.S)
CELL = re.compile(r'<w:tc>(<w:tcPr>.*?</w:tcPr>)(.*?)</w:tc>', re.S)


def fill_table(tbl, rows, widths=None, size=20):
    """양식의 표를 채운다. rows의 None 칸은 양식 글자를 그대로 둔다. 줄이 모자라면 마지막 줄을 복사해 늘린다."""
    old_rows = ROW.findall(tbl)
    head = tbl[:tbl.index('<w:tr>')]
    if widths:
        grid = ''.join(f'<w:gridCol w:w="{w}"/>' for w in widths)
        head = head[:head.index('<w:tblGrid>')] + f'<w:tblGrid>{grid}</w:tblGrid>'
    while len(old_rows) < len(rows):
        old_rows.append(strip_para_ids(old_rows[-1]))
    new_rows = []
    # 양식 글자를 그대로 두는 칸의 문단 아래 여백(6pt)을 없앤다. 지난 과제 보고서와 같고, 내용 칸과 줄 높이가 맞는다.
    old_rows = [row.replace('<w:spacing w:line="240" w:lineRule="auto"/>',
                            '<w:spacing w:after="0" w:line="240" w:lineRule="auto"/>') for row in old_rows]
    for r, (values, row) in enumerate(zip(rows, old_rows)):
        row = row_properties(row, header=r == 0)
        if values is None:  # 제목 줄처럼 줄 전체를 그대로 둘 때
            new_rows.append(row)
            continue
        cells = CELL.findall(row)
        if len(cells) != len(values):
            raise SystemExit(f'표의 칸 수가 다름: {len(cells)}칸에 {len(values)}개')
        tcs = ''.join(f'<w:tc>{tcpr}{body if value is None else cell_paragraphs(value, size)}</w:tc>'
                      for (tcpr, body), value in zip(cells, values))
        new_rows.append(row[:row.index('<w:tc>')] + tcs + '</w:tr>')
    return head + ''.join(new_rows) + '</w:tbl>'


def row_properties(row, header):
    """양식의 줄 속성 <w:cantSplit w:val="1"/>은 한워드 2024가 듣지 않아 줄이 두 쪽에 걸쳐 나뉜다 (12.7 확인).
    값 없는 모양으로 바꾸고, 첫 줄은 표가 다음 쪽으로 넘어가면 다시 나오는 제목 줄로 한다."""
    props = '<w:trPr><w:cantSplit/>' + ('<w:tblHeader/>' if header else '') + '</w:trPr>'
    first_cell = row.index('<w:tc>')
    before = re.sub(r'<w:trPr>.*?</w:trPr>', '', row[len('<w:tr>'):first_cell], flags=re.S)  # tblPrEx가 있으면 trPr보다 앞
    return '<w:tr>' + before + props + row[first_cell:]


def strip_para_ids(xml):
    """복사한 문단의 w14:paraId가 겹치지 않게 문단 속성을 지운다."""
    return re.sub(r'<w:p [^>]*>', '<w:p>', xml)


# ── 코드 블록 ─────────────────────────────────────────────

def display_width(text):
    # 고정폭 글꼴에서 한글은 영문 1.8칸쯤 차지한다 (지난 보고서에서 맞춰 본 값)
    return sum(1.8 if ('\uac00' <= ch <= '\ud7a3' or '\u3130' <= ch <= '\u318f') else 1 for ch in text)


WIDE_BLOCKS = []


def fit_size(lines):
    """본문 폭(셀 여백 뺀 10520twip)에 Consolas 8.5pt(sz 17)는 112칸쯤 들어간다. 넘치면 글자를 줄인다."""
    widest = max((display_width(''.join(t for t, _ in segs)) for segs in lines), default=0)
    for size in (17, 16, 15):
        if widest <= 112 * 17 / size:
            return size
    WIDE_BLOCKS.append(widest)
    return 15


def code_block(lines, size=None):
    """lines: 줄마다 [(글자, (색, 굵게, 기울임))]. 한 칸짜리 표 안에 줄마다 문단 하나로 넣는다."""
    size = size or fit_size(lines)
    line_height = size * 14
    paras = []
    for segs in lines:
        runs = ''.join(run(text, mono=True, color=style[0], bold=style[1], italic=style[2], size=size)
                       for text, style in segs if text)
        ppr = ('<w:wordWrap w:val="0"/><w:autoSpaceDE w:val="0"/><w:autoSpaceDN w:val="0"/>'
               f'<w:spacing w:before="0" w:after="0" w:line="{line_height}" w:lineRule="exact"/><w:jc w:val="left"/>'
               f'<w:rPr>{MONO_FONT}<w:sz w:val="{size}"/><w:szCs w:val="{size}"/></w:rPr>')
        paras.append(f'<w:p><w:pPr>{ppr}</w:pPr>{runs}</w:p>')
    # 한 쪽보다 긴 블록은 나눠지게 둔다. 짧은 블록만 쪽이 바뀌는 곳에서 갈라지지 않게 한다.
    keep = '<w:cantSplit/>' if len(lines) <= 30 else ''
    table = ('<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:jc w:val="center"/>'
             f'<w:tblBorders>{borders("B8C2CC")}</w:tblBorders><w:tblLayout w:type="fixed"/>'
             '<w:tblCellMar><w:top w:w="100" w:type="dxa"/><w:left w:w="170" w:type="dxa"/>'
             '<w:bottom w:w="100" w:type="dxa"/><w:right w:w="110" w:type="dxa"/></w:tblCellMar>'
             '<w:tblLook w:val="0000"/></w:tblPr><w:tblGrid><w:gridCol w:w="10800"/></w:tblGrid>'
             f'<w:tr><w:trPr>{keep}</w:trPr><w:tc><w:tcPr><w:tcW w:w="10800" w:type="dxa"/>'
             '<w:shd w:val="clear" w:color="auto" w:fill="F7F9FB"/></w:tcPr>'
             + ''.join(paras) + '</w:tc></w:tr></w:tbl>')
    return [table, p_spacer()]


def code(title, lines, size=None):
    return [p_title(title)] + code_block(lines, size)


# Java 색칠: 파일 전체가 아니라 보고서에 넣는 조각만 나눈다
JAVA_TOKEN = re.compile(r'''
   (?P<textblock>"""[\s\S]*?""")
  |(?P<linecomment>//[^\n]*)
  |(?P<javadoc>/\*\*[\s\S]*?\*/)
  |(?P<blockcomment>/\*[\s\S]*?\*/)
  |(?P<string>"(?:\\.|[^"\\\n])*")
  |(?P<char>'(?:\\.|[^'\\\n])+')
  |(?P<annotation>@[A-Za-z]\w*)
  |(?P<number>\b\d[\d_]*(?:\.\d+)?[LlFfDd]?\b)
  |(?P<ident>[A-Za-z_$][\w$]*)
  |(?P<space>[ \t]+)
  |(?P<newline>\n)
  |(?P<other>.)
''', re.X)

JAVA_KEYWORDS = set('''abstract assert boolean break byte case catch char class const continue default do double
else enum extends final finally float for goto if implements import instanceof int interface long native new package
private protected public return short static strictfp super switch synchronized this throw throws transient try void
volatile while var record yield true false null'''.split())

TOKEN_STYLE = {'textblock': STRING, 'string': STRING, 'char': STRING, 'linecomment': COMMENT,
               'blockcomment': COMMENT, 'javadoc': JAVADOC, 'annotation': ANNOTATION, 'number': NUMBER}

TYPE = r'(?:[A-Z][\w.]*(?:<[^;=(){}]*?>)?(?:\[\])?|int|long|boolean|double|char|byte|short|float|var)'


def find_locals(code_text):
    """지역 변수와 매개변수 이름 (Eclipse처럼 갈색으로 칠하려고). 문자열과 주석은 지우고 찾는다."""
    bare = JAVA_TOKEN.sub(lambda m: ' ' if m.lastgroup in TOKEN_STYLE and m.lastgroup not in ('number', 'annotation')
                          else m.group(), code_text)
    names = set(re.findall(TYPE + r'\s+([a-z]\w*)\s*(?=[=;,):])', bare))
    names |= set(re.findall(r'\b([a-z]\w*)\s*->', bare))
    for group in re.findall(r'\(([a-z]\w*(?:\s*,\s*[a-z]\w*)+)\)\s*->', bare):
        names |= {n.strip() for n in group.split(',')}
    return names


def java_lines(code_text, fields=()):
    local_names = find_locals(code_text)
    tokens = [(m.lastgroup, m.group()) for m in JAVA_TOKEN.finditer(code_text)]
    lines = [[]]
    for i, (kind, text) in enumerate(tokens):
        style = TOKEN_STYLE.get(kind, PLAIN)
        if kind == 'ident':
            calls = next((t for k, t in tokens[i + 1:] if k != 'space'), '') == '('
            if text in JAVA_KEYWORDS:
                style = KEYWORD
            elif re.fullmatch(r'[A-Z][A-Z0-9_]+', text):
                style = CONSTANT
            elif text in fields and not calls:
                style = FIELD
            elif text in local_names and not calls:
                style = LOCAL
        for j, part in enumerate(text.split('\n')):
            if j:
                lines.append([])
            if part:
                lines[-1].append((part, style))
    while lines and not lines[-1]:
        lines.pop()
    return lines


def source_lines(rel):
    return (SRC / rel).read_text(encoding='utf-8').replace('\r\n', '\n').split('\n')


def method(rel, signature, with_doc=False):
    """signature가 든 줄부터 짝이 맞는 }까지. 바로 위의 @Override 같은 주석(annotation)도 넣는다."""
    lines = source_lines(rel)
    text = '\n'.join(lines)
    hits = [i for i, line in enumerate(lines) if signature in line]
    if len(hits) != 1:
        raise SystemExit(f'{rel}에서 "{signature}"를 하나로 찾지 못함 ({len(hits)}개). 코드가 바뀌었으면 이 스크립트도 고친다.')
    sig = hits[0]
    start = sig
    while start > 0 and lines[start - 1].strip().startswith('@'):
        start -= 1
    if with_doc and lines[start - 1].strip().endswith('*/'):
        while not lines[start - 1].strip().startswith('/**'):
            start -= 1
        start -= 1
    depth = 0
    for m in JAVA_TOKEN.finditer(text, sum(len(line) + 1 for line in lines[:sig])):
        if m.lastgroup == 'other' and m.group() in '{}':
            depth += 1 if m.group() == '{' else -1
            if depth == 0:
                return lines[start:text.count('\n', 0, m.start()) + 1]
    raise SystemExit(f'{rel}: {signature}의 끝을 찾지 못함')


def lines_between(rel, first, last):
    lines = source_lines(rel)
    a = next(i for i, line in enumerate(lines) if first in line)
    b = next(i for i in range(a, len(lines)) if last in lines[i])
    return lines[a:b + 1]


def omit(lines, first, last, note, extra=0):
    """first가 든 줄부터 last가 든 줄(+extra줄)까지를 주석 한 줄로 바꾼다. 보고서에 다 싣기 긴 부분을 줄일 때."""
    a = next(i for i, line in enumerate(lines) if first in line)
    b = next(i for i in range(a, len(lines)) if last in lines[i]) + extra
    indent = lines[a][:len(lines[a]) - len(lines[a].lstrip())]
    return lines[:a] + [f'{indent}// … {note}'] + lines[b + 1:]


def dedent(lines):
    width = min(len(line) - len(line.lstrip()) for line in lines if line.strip())
    return [line[width:] for line in lines]


def java(title, pieces, fields=()):
    """pieces: 줄 목록들. 빈 줄 하나를 사이에 두고 잇는다."""
    joined = []
    for k, piece in enumerate(pieces):
        if k:
            joined.append('')
        joined.extend(piece)
    return code(title, java_lines('\n'.join(dedent(joined)), set(fields)))


# JSON 색칠 (한 줄씩: 보기 좋게 줄을 나눈 JSON은 문자열이 줄을 넘지 않는다)
JSON_TOKEN = re.compile(r'(?P<string>"(?:\\.|[^"\\])*")|(?P<number>-?\d+(?:\.\d+)?)|(?P<lit>true|false|null)'
                        r'|(?P<space>\s+)|(?P<other>.)')


def json_segments(line):
    tokens = [(m.lastgroup, m.group()) for m in JSON_TOKEN.finditer(line)]
    segs = []
    for i, (kind, text) in enumerate(tokens):
        if kind == 'string':
            is_key = next((t for k, t in tokens[i + 1:] if k != 'space'), '') == ':'
            segs.append((text, JSON_KEY if is_key else STRING))
        elif kind == 'number':
            segs.append((text, NUMBER))
        elif kind == 'lit':
            segs.append((text, KEYWORD))
        else:
            segs.append((text, PLAIN))
    return segs


def note_line(text, indent=0):
    return [(' ' * indent + text, GRAY_NOTE)]


# ── 실제 자료 읽기 ────────────────────────────────────────

def student_info():
    """표지의 학번·이름·GitHub 주소. 파일이 없어도 (저장소를 새로 내려받은 경우) 보고서는 만들어지게 빈 값을 돌려준다."""
    if not STUDENT_FILE.exists():
        return {}
    return json.loads(STUDENT_FILE.read_text(encoding='utf-8'))


def test_results():
    reports = sorted(SUREFIRE.glob('TEST-*.xml'))
    if not reports:
        raise SystemExit('테스트 결과가 없습니다. 먼저 mvn package를 실행하세요 (target/surefire-reports).')
    per_class = {}
    for path in reports:
        suite = ET.parse(path).getroot()
        bad = sum(int(suite.get(k, 0)) for k in ('failures', 'errors', 'skipped'))
        if bad:
            raise SystemExit(f'통과하지 않은 테스트가 있습니다: {path.name}. 고친 뒤 다시 만드세요.')
        per_class[suite.get('name').rsplit('.', 1)[-1]] = int(suite.get('tests'))
    ran_on = datetime.fromtimestamp(max(p.stat().st_mtime for p in reports)).strftime('%Y-%m-%d')
    return per_class, ran_on


def sql_counts():
    """SQL 파일 머리의 '자격증·연도 1226개 (…) · 일정 2847행' 줄 (scripts/make-schedule-sql.ps1이 쓴다)."""
    text = SQL_FILE.read_text(encoding='utf-8')
    m = re.search(r'-- 자격증·연도 (\d+)개 \((.*?)\) · 일정 (\d+)행', text)
    if not m:
        raise SystemExit('sql/exam_finder.sql에서 받아 둔 일정 수를 찾지 못함')
    return int(m.group(1)), int(m.group(3))


def mysql_results(path):
    """mysql -t 출력에서 표들을 읽는다: [(열 이름들, 행들)]"""
    lines = path.read_text(encoding='utf-8').replace('\r\n', '\n').split('\n')
    tables = []
    i = 0
    while i < len(lines):
        if not lines[i].startswith('mysql> '):
            i += 1
            continue
        header = [c.strip() for c in lines[i + 2].strip().strip('|').split('|')]
        rows = []
        j = i + 4
        while j < len(lines) and lines[j].startswith('|'):
            rows.append([c.strip() for c in lines[j].strip().strip('|').split('|')])
            j += 1
        tables.append((header, rows))
        i = j
    return tables


def ascii_table(header, rows, columns):
    """mysql 콘솔과 같은 모양으로 고른 열만 다시 그린다."""
    idx = [header.index(c) for c in columns]
    data = [[row[k] for k in idx] for row in rows]
    widths = [max([len(c)] + [len(r[n]) for r in data]) for n, c in enumerate(columns)]
    numeric = [all(re.fullmatch(r'\d+', r[n]) for r in data) for n in range(len(columns))]
    border = [('+' + '+'.join('-' * (w + 2) for w in widths) + '+', GRAY)]

    def line(values, head=False):
        segs = [('|', GRAY)]
        for n, value in enumerate(values):
            text = value.rjust(widths[n]) if numeric[n] and not head else value.ljust(widths[n])
            style = PLAIN_BOLD if head else (GRAY_NOTE if value == 'NULL' else PLAIN)
            segs += [(' ' + text + ' ', style), ('|', GRAY)]
        return segs

    return [border, line(columns, head=True), border] + [line(r) for r in data] + [border]


# 가리지 않은 인증키: serviceKey= 뒤에 긴 키 문자열. 코드 속 정규식 "serviceKey=[^&]*"는 걸리지 않는다
LEAKED_KEY = re.compile(r'serviceKey=[A-Za-z0-9%+/=]{20,}')

LOG_LINE = re.compile(r'^\S+ (\d\d:\d\d:\d\d)\.\d+ \S+ \[[^\]]+\] com\.examfinder\.\w+\.(\w+)\.\w+ (.*)$')


def server_log_lines():
    """개발용 Tomcat 로그(docs/report/server-log-2026-12-07.txt)를 시각, 클래스, 메시지만 남겨 줄인다."""
    entries = []
    for raw in (REPORT_DIR / 'server-log-2026-12-07.txt').read_text(encoding='utf-8').splitlines():
        m = LOG_LINE.match(raw)
        if m:
            entries.append(m.groups())
    if LEAKED_KEY.search('\n'.join(e[2] for e in entries)):
        raise SystemExit('서버 로그에 가리지 않은 인증키가 있음')

    def entry(time, cls, message):
        head = [(time + ' ', GRAY), (cls.ljust(16), PLAIN_BOLD)]
        api = re.match(r'(시험일정 API \d+ \d+ms) \S*?\?(serviceKey=\*\*\*\*)(\S*)', message)
        if not api:
            return [head + [(message, PLAIN)]]
        return [head + [(api.group(1), PLAIN)],
                [(' ' * 9 + '…?', GRAY), (api.group(2), ALERT), (api.group(3), PLAIN)]]

    def pick(cls, text):
        hits = [e for e in entries if e[1] == cls and text in e[2]]
        if not hits:
            raise SystemExit(f'서버 로그에서 {cls} "{text}"를 찾지 못함')
        return hits[0]

    out = []
    for e in (pick('StartupListener', '하루 1번'), pick('StartupListener', '나눠 받기')):
        out += entry(*e)
    for e in (pick('QualExamClient', 'implYy=2026&qualgbCd=T'), pick('ScheduleWatcher', 'T 2026'),
              pick('QualExamClient', 'implYy=2027&qualgbCd=T'), pick('ScheduleWatcher', 'T 2027')):
        out += entry(*e)
    out.append(note_line('… S 2026, S 2027도 같은 모양 (4줄 줄임)', 9))
    for e in (pick('QualExamClient', 'implYy=2026&qualgbCd=T&jmCd=2290'),
              pick('QualExamClient', 'implYy=2027&qualgbCd=T&jmCd=2290')):
        out += entry(*e)
    out.append(note_line('… jmCd=7780, 7910, 7892도 같은 모양 (6줄 줄임)', 9))
    out += entry(*pick('ScheduleFiller', '나눠 받기'))
    return out


# ── 양식 읽기 ─────────────────────────────────────────────

def top_elements(body):
    """body 바로 아래의 문단, 표, 구역 속성을 차례로 나눈다 (안쪽 표의 문단은 표에 포함)."""
    out = []
    pos = 0
    start_tag = re.compile(r'<(w:p|w:tbl|w:sectPr)[ >]')
    while pos < len(body):
        m = start_tag.search(body, pos)
        if not m:
            break
        tag = m.group(1)
        pattern = re.compile(r'<(/?)' + tag + r'([ >/])')
        depth = 0
        j = m.start()
        while True:
            t = pattern.search(body, j)
            end = body.index('>', t.start())
            if t.group(1) == '':
                if body[end - 1] != '/':
                    depth += 1
                elif depth == 0:
                    break
            else:
                depth -= 1
            j = end + 1
            if depth == 0:
                break
        out.append(body[m.start():end + 1])
        pos = end + 1
    return out


def plain_text(xml):
    return ''.join(re.findall(r'<w:t[^>]*>([^<]*)</w:t>', xml)).replace('&lt;', '<').replace('&gt;', '>') \
        .replace('&amp;', '&')


class Template:
    def __init__(self, body):
        self.els = top_elements(body)
        if ''.join(self.els) != body:
            raise SystemExit('양식 본문을 나누지 못함 (예상하지 못한 요소가 있음)')
        self.texts = [plain_text(e) for e in self.els]
        self.changes = {}

    def find(self, text, after=0, prefix=False):
        for i in range(after, len(self.els)):
            t = self.texts[i]
            if t == text or (prefix and t.startswith(text)):
                return i
        raise SystemExit(f'양식에서 "{text}"를 찾지 못함. 양식이 바뀌었으면 이 스크립트도 고친다.')

    def expect(self, i, texts):
        """양식의 글머리 순서가 이 스크립트가 아는 것과 같은지 본다. 다르면 내용이 엉뚱한 글머리에 붙는다."""
        if self.texts[i:i + len(texts)] != texts:
            raise SystemExit(f'양식의 글머리가 다름: {self.texts[i:i + len(texts)]} (기대: {texts})')

    def tables(self):
        return [i for i, e in enumerate(self.els) if e.startswith('<w:tbl')]

    def put(self, i, xmls):
        if i in self.changes:
            raise SystemExit(f'같은 자리를 두 번 바꿈: {i} {self.texts[i]}')
        self.changes[i] = xmls

    def drop(self, i):
        self.put(i, [])

    def labeled(self, i, content='', label=None, keep_next=False):
        """양식의 '기능 설명:' 같은 글머리 문단에 굵은 이름표와 내용을 붙인다. 글머리 모양(pPr)은 그대로 둔다."""
        ppr = re.search(r'<w:pPr>.*?</w:pPr>', self.els[i]).group()
        if keep_next:
            ppr = ppr.replace('<w:pPr>', '<w:pPr><w:keepNext/>', 1)
        label = label or self.texts[i]
        runs = run(label, bold=True) + (run(' ') + rich(content) if content else '')
        return f'<w:p>{ppr}{runs}</w:p>'

    def heading(self, i, text, copy=False):
        xml = self.els[i]
        if copy:
            xml = strip_para_ids(re.sub(r'<w:bookmark(Start|End)[^>]*/>', '', xml))
        return re.sub(r'(<w:t xml:space="preserve">)[^<]*(</w:t>)', lambda m: m.group(1) + esc(text) + m.group(2),
                      xml, count=1)

    def drop_blanks_before_chapters(self):
        """장 제목(Heading1) 바로 앞의 빈 문단을 뺀다. 제목에 이미 위 여백(24pt)이 있다. 지난 과제 보고서와 같다."""
        for i in range(len(self.els) - 1):
            blank = self.els[i].startswith('<w:p') and not self.texts[i] and '<w:drawing' not in self.els[i]
            if blank and '<w:pStyle w:val="Heading1"/>' in self.els[i + 1]:
                self.drop(i)

    def build(self):
        return ''.join(''.join(self.changes[i]) if i in self.changes else e for i, e in enumerate(self.els))


# ── 내용 ─────────────────────────────────────────────────

def fill(tpl, media):
    tests, tests_ran_on = test_results()
    test_total = sum(tests.values())
    fetch_pairs, schedule_rows = sql_counts()
    sample_count = len(list(SAMPLES.glob('*.json')))
    t_info, t_features, t_env, t_structure, t_api, t_db, t_ai = tpl.tables()
    student = student_info()
    tpl.drop_blanks_before_chapters()

    # 기본 정보
    tpl.put(t_info, [fill_table(tpl.els[t_info], [
        None,
        [None, '틈새시험 (exam-finder) — 비는 기간에 볼 수 있는 국가자격 시험 찾기'],
        [None, student.get('student', '[[학번 / 이름 (docs/report/student.local.json)]]')],
        [None, '관심 있는 자격증과 내가 비는 기간을 넣으면, 그 기간에 겹치는 시험과 원서접수 날짜를 보여 주는 웹 서비스'],
        [None, '2026-12-05 ~ 2026-12-20'],
        [None, '공공데이터포털 — 한국산업인력공단_국가자격 시험일정 조회 서비스 (`getQualExamSchdList`)'],
        [None, 'Java 25 / Tomcat 11.0.27 / Maven / MySQL 8.0.44'],
        [None, student.get('github', '[[GitHub 주소 (docs/report/student.local.json)]]')],
    ], widths=[2400, 8400], size=BODY_SIZE)])

    # 1.1 개발 목적 및 배경: 질문 세 줄과 "작성 내용:"은 두고 "(여기에 작성)"을 채운다
    tpl.put(tpl.find('(여기에 작성)'), [
        p_body('**어떤 서비스인가.** 관심 있는 자격증을 담고 시간이 비는 기간(방학, 휴가 등)을 넣으면, 그 기간과 '
               '시험 기간이 겹치는 국가자격 시험과 원서접수 날짜를 한 화면에 보여 주는 웹 서비스다. 한국산업인력공단이 '
               '시행하는 국가자격 613종목(국가기술자격 513종목, 국가전문자격 100종목)을 다룬다.'),
        p_body('**왜 만들었나.** 자격증 시험을 준비할 때 어떤 자격증 시험이 언제 열리는지 찾고, 그 일정이 학교 시험 같은 '
               '다른 일정과 겹치는지 계산하는 일이 번거로웠다. 이 과정을 간소화하고 싶었다.'),
        p_body('**어떤 문제를 해결하나.** 큐넷(자격시험 공식 사이트)의 일정표는 시험을 기준으로 정리되어 있어서, '
               '여러 자격증의 일정을 내가 비는 날짜와 견주려면 하나씩 직접 맞춰 봐야 한다. 틈새시험은 이것을 '
               '"비는 기간 → 그때 볼 수 있는 시험" 순서로 바꾼다. 예를 들어 겨울방학(2026.12.21–2027.2.28)을 고르면 '
               '그 기간에 시험이 있는 자격증 68개를 분야별로 보여 주고, 담아 둔 자격증은 첫 화면에서 "내내 비어 있음" 또는 '
               '"일부 겹침"과 원서접수가 시작되기까지 남은 날을 알려 준다.'),
    ])

    # 1.2 주요 기능
    tpl.put(t_features, [fill_table(tpl.els[t_features], [
        None,
        [None, '내 시험 (겹치는 시험)',
         '담은 자격증의 시험 기간을 넣어 둔 비는 기간과 견주어, 겹치는 시험을 "내내 비어 있음" 또는 "일부 겹침"과 '
         '겹치는 날 수로 보여 준다. 원서접수가 급한 순서로 놓고 접수 상태(접수 중, 접수 예정 · 8일 뒤 시작 등)를 함께 쓴다.'],
        [None, '비는 기간 관리',
         '달력에서 시작하는 날과 끝나는 날을 눌러 기간을 넣고, 고치고, 지운다. 화면은 `fetch`로 RESTful API '
         '(`/api/periods`의 GET·POST·PUT·DELETE)를 부른다.'],
        [None, '시험 찾기',
         '비는 기간 하나를 고르면 613종목 중 그 기간에 시험이 있는 자격증만 분야별로 보여 준다. 분야와 이름으로 '
         '더 좁히고, [담기]로 바로 담는다.'],
        [None, '자격증 담기와 일정 받기',
         '자격증을 담으면(20개까지) 공공데이터포털 시험일정 API에서 올해와 내년 일정을 받아 MySQL에 저장한다. 서버는 '
         '하루 1번 새 일정이 나왔는지 확인하고, 1시간마다 모든 종목의 일정을 나눠 받는다.'],
        [None, '자격증 일정표',
         '한 자격증의 회차별 필기·실기 원서접수, 시험, 발표 날짜를 1–12월 한 줄 일정표와 카드로 보여 준다. 일정을 받은 '
         '시각과, API 일정이 큐넷과 다를 수 있는 부분을 함께 쓴다.'],
    ], widths=[900, 2700, 7200])])

    # 1.3 주요 화면
    tpl.drop(tpl.find('-- 서비스를 명확히', prefix=True))
    # 설명을 그림 앞에 둔다 (12.19). 그림을 먼저 두면 남은 자리에 들어가지 못해 앞 쪽 아래가 반쯤 빈다.
    tpl.put(tpl.find('[서비스 메인 화면 캡처]'), [
        p_dot('담은 자격증과 비는 기간이 없을 때는 쓰는 순서(① 자격증 담기 ② 비는 기간 넣기 ③ 여기서 확인)를 보여 준다 (그림 1-1).'),
        p_dot('[예시로 둘러보기]를 누르면 예시 자격증 두 개(한식조리기능사, 정보처리기사)와 오늘부터 3개월인 예시 기간이 '
              '담겨, 넣는 과정 없이 결과 화면을 바로 볼 수 있다.'),
        p_dot('로그인 없이 쓰는 서비스라 방문자는 쿠키(`ef_id`)에 담긴 무작위 ID로 구분한다.'),
    ] + media.figure(
        [('screen-first-visit.png', 6.5)], '그림 1-1. 처음 방문한 사람이 보는 첫 화면 — 쓰는 순서 세 단계와 [예시로 둘러보기]'))
    tpl.put(tpl.find('[주요 기능 화면 캡처]'), [
        p_dot('그림 1-2 위쪽의 요약 "자격증 4개 · 비는 기간 2개 · 12월 7일 (월) 기준"처럼, 결과는 한국 시간의 오늘을 기준으로 계산한다.'),
        p_dot('제과기능사, 지게차운전기능사, 한식조리기능사의 2026년 41회 필기(12.21–12.23)가 겨울방학 안에 모두 들어 '
              '"내내 비어 있음 · 3일"로 나온다. 원서접수(12.15–12.16)는 아직 시작 전이라 "접수 예정 · 8일 뒤 시작"이다.'),
        p_dot('2027년 일정이 아직 공고되지 않은 자격증은 "2027년 일정이 아직 없습니다"로 알려, 겹치는 시험이 없는 것과 '
              '일정이 아직 없는 것을 구별한다.'),
    ] + media.figure(
        [('screen-home.png', 6.5)], '그림 1-2. 첫 화면 "내 시험" — 비는 기간과 겹치는 시험을 원서접수가 급한 순서로 보여 준다') + [
        p_body('비는 기간, 시험 찾기, 자격증 일정표 화면은 5장의 기능 설명에, 휴대폰 화면은 7.1에 넣었다.'),
    ])

    # 2장은 새 쪽에서 시작한다. 한워드에서 앞 쪽 끝에 장 제목과 2.1 표의 제목 줄만 남았다 (12.19). Word는 원래 새 쪽이다.
    i_2 = tpl.find('2. 시스템 설계')
    tpl.put(i_2, [page_break_before(tpl.els[i_2])])

    # 2.1 개발 환경
    tpl.drop(tpl.find('-- 아래 사용 기술', prefix=True))
    tpl.put(t_env, [fill_table(tpl.els[t_env], [
        None,
        [None, 'Java 25 (Eclipse Temurin 25.0.3)'],
        [None, 'JSP 4.0, Servlet 6.1, JSTL 3.0, EL 6.0, JavaScript(`fetch`로 REST API 호출)'],
        [None, 'Eclipse IDE for Enterprise Java and Web Developers 2026-09, MySQL Workbench 8.0, Git'],
        [None, 'Apache Tomcat 11.0.27'],
        [None, 'Maven (WAR 패키징, 라이브러리 관리, 테스트 실행)'],
        [None, 'MySQL 8.0.44, MySQL Connector/J 9.7.0 (JDBC)'],
        [None, 'Bootstrap 5.3.3, Bootstrap Icons 1.11.3, Pretendard 글꼴 (CDN). 달력과 한 줄 일정표는 라이브러리 없이 직접 만들었다'],
        [None, 'Jackson (jackson-databind 2.22.4) — 외부 API 응답 파싱과 REST API의 JSON 응답'],
        [None, f'JDK `HttpClient`(외부 API 호출), JUnit 5.14.4 (테스트 {test_total}개)'],
    ], widths=[2400, 8400], size=BODY_SIZE)])

    # 2.2 시스템 구성도
    tpl.drop(tpl.find('브라우저, JSP/Servlet', prefix=True))
    # 설명을 그림 앞에 둔다 (7-4, 12.7). 그림 뒤에 두면 2.1 표 아래가 반쯤 빈 채로 그림이 다음 쪽으로 넘어갔다.
    tpl.put(tpl.find('[시스템 구성도 삽입]'), [
        p_dot('화면은 두 가지 방식으로 만든다. 페이지를 열면 Servlet이 Service에서 결과를 받아 JSP(JSTL)로 HTML을 만든다. '
              '담기, 기간 추가·고치기·지우기처럼 페이지 안에서 바뀌는 동작은 `app.js`가 `fetch`로 RESTful API를 부르고 JSON을 받는다.'),
        p_dot('외부 API는 일정을 받아 저장할 때만 부른다. 화면은 언제나 MySQL에 저장된 일정을 읽으므로, API가 느리거나 멈춰도 '
              '저장된 일정과 그 일정을 받은 시각을 보여 줄 수 있다.'),
        p_dot('서버가 켜지면 `StartupListener`가 두 백그라운드 작업을 켠다. `ScheduleWatcher`는 하루 1번 자격구분·연도별 전체 '
              '건수를 확인해 바뀌었으면 담긴 자격증을 새로 받고, `ScheduleFiller`는 1시간마다 100개씩, 하루 700개까지 모든 종목을 '
              '나눠 받는다. 개발계정의 호출 한도는 하루 1,000번이다.'),
        p_dot(f'DB 비밀번호와 API 인증키는 `AppConfig`가 환경변수나 저장소에 올리지 않는 `app.properties`에서 읽는다. 제출하는 '
              f'파일에는 들어 있지 않다. 인증키가 없으면 백그라운드 작업을 켜지 않고, SQL 파일에 넣어 둔 일정(자격증·연도 '
              f'{fetch_pairs:,}개, {schedule_rows:,}행)으로 화면을 보여 준다.'),
    ] + media.figure([('diagram-system.png', 7.5)], '그림 2-1. 시스템 구성도'))

    # 2.3 프로젝트 구조
    tpl.drop(tpl.find('주요 패키지 및 클래스의 역할을 설명한다.'))
    tpl.put(t_structure, [fill_table(tpl.els[t_structure], [
        None,
        ['Controller (Servlet)\n`web`',
         '`HomeServlet`(첫 화면 "내 시험"), `CertsServlet`(시험 찾기), `CertServlet`(자격증 일정표), `PeriodsServlet`(비는 기간). '
         '요청 값을 읽어 Service를 부르고, 화면에 맞게 다듬은 값(`HomeView`, `StageView` 등)을 request에 담아 JSP로 넘긴다. '
         '`Visitor`는 쿠키로 방문자를 구분한다.'],
        ['Model (Java 클래스)\n`model`',
         '`Cert`(자격증), `FreePeriod`(비는 기간), `ExamSchedule`(API 일정 한 행), `ExamStage`(시험 단계: 접수·시험·발표 한 벌), '
         '`DateRange`, `FetchState`, `WatchState`. 모두 값만 담는 record다.'],
        ['DAO\n`dao`',
         '`CertDao`, `GoalDao`, `PeriodDao`, `ScheduleDao`, `WatchDao`가 `PreparedStatement`로 SQL을 실행한다. `Db`는 연결, '
         '`DbErrors`는 MySQL 오류 번호 구분, `NamedLock`은 서버가 둘 켜져 있어도 나눠 받기를 한 서버만 하게 하는 MySQL 이름 잠금이다.'],
        ['Service\n`service`',
         '핵심 규칙 `ExamStages`(API 행 → 시험 단계), `ExamMatcher`(겹침 판정), `RegistrationStatus`(접수 상태), `ExamFinder`(시험 찾기), '
         '`PeriodRules`(날짜 검사), `FetchPolicy`(24시간 규칙)는 화면과 DB 없이 테스트한다. `PeriodService`, `GoalService`, '
         '`CertService`, `MatchService`, `ScheduleService`가 DAO와 규칙을 잇고, `ScheduleWatcher`와 `ScheduleFiller`는 백그라운드 작업이다.'],
        ['JSP\n`WEB-INF/views`',
         '`home.jsp`, `certs.jsp`, `cert.jsp`, `periods.jsp`, `error.jsp`와 공통 조각(`common/header.jspf` 등). JSTL과 EL로만 '
         '출력하고 Java 코드(스크립틀릿)는 넣지 않았다. 화면 동작은 `assets/app.js`, 모양은 `assets/app.css`.'],
        ['RESTful API\n`rest`',
         '`PeriodApi`(`/api/periods`), `GoalApi`(`/api/goals`), `CertApi`(`/api/certs`), `MatchApi`(`/api/matches`). '
         '`JsonServlet`이 JSON 읽기·쓰기와 오류 응답(`{"error": {"code", "message"}}`)을 맡는다.'],
        ['API 연동 모듈\n`external`',
         '`QualExamClient`(시험일정 API 요청), `QualExamParser`(JSON 파싱과 오류 구분), `ExternalApiException`(실패 종류 4가지).'],
        ['설정\n`config`',
         '`AppConfig`(환경변수나 `app.properties`에서 설정 읽기), `KoreaTime`(한국 시간의 오늘), `StartupListener`(백그라운드 작업 켜기), '
         '`MissingConfigException`.'],
    ], widths=[2600, 8200])])
    tpl.put(tpl.find('[프로젝트 디렉터리 구조 캡처]'), media.figure(
        # eclipse-project.png 한 장을 src 폴더 앞에서 둘로 나눈 것 (12.19). 한 장으로 넣으면 쪽의 절반을 넘는다.
        [('eclipse-project-1.png', 3.2), ('eclipse-project-2.png', 3.2)],
        '그림 2-2. Eclipse의 Project Explorer — 제출하는 압축파일을 새 워크스페이스로 가져온 모습 (왼쪽 아래에서 오른쪽 위로 이어짐)') + [
        p_body('테스트(`src/test/java`)도 같은 7개 패키지로 나누었고, 실제로 받은 API 응답 파일을 `src/test/resources/samples/`에 두어 '
               '테스트 입력으로 쓴다.'),
    ])

    # 3.1 API 조사
    tpl.put(t_api, [fill_table(tpl.els[t_api], [
        None,
        [None, '한국산업인력공단_국가자격 시험일정 조회 서비스 (오퍼레이션 `getQualExamSchdList`)'],
        [None, '한국산업인력공단 (공공데이터포털에서 제공)'],
        [None, '공공데이터포털 https://www.data.go.kr\n큐넷 https://www.q-net.or.kr (같은 일정을 사람이 보는 공식 사이트)'],
        [None, 'https://www.data.go.kr/data/15074408/openapi.do'],
        [None, '국가기술자격·국가전문자격의 연도별·회차별 시험일정: 필기·실기 원서접수 시작·끝, 시험 시작·끝, 합격 발표일'],
        [None, 'JSON (XML도 제공. `dataFormat=json`으로 요청한다)'],
        [None, '공공데이터포털 인증키 (요청 변수 `serviceKey`). 개발계정은 자동승인, 하루 1,000번까지. '
               '이 서비스는 환경변수 `EXAM_API_KEY`로 키를 넣는다.'],
    ], widths=[2400, 8400], size=BODY_SIZE)])

    # 3.2 API 요청 및 응답
    request = method('external/QualExamClient.java', 'private QualExamParser.Page request(')
    tpl.put(tpl.find('[API 요청 Java 코드 첨부]'), [
        p_body('요청 주소는 `https://apis.data.go.kr/B490007/qualExamSchd/getQualExamSchdList`이고 GET으로 부른다. 자격증 하나의 '
               '한 해 일정은 종목코드(`jmCd`)와 시행년도(`implYy`)를 넣어 부르고, 한 페이지 50행씩 `totalCount`만큼 받는다.'),
        p_title('표 3-1. 요청 변수'),
        new_table([
            ['변수', '뜻', '이 서비스에서 넣는 값'],
            ['`serviceKey`', '인증키 (필수)', '설정의 `EXAM_API_KEY`'],
            ['`numOfRows`, `pageNo`', '한 페이지 결과 수, 페이지 번호 (필수)', '50, 1부터. 새 일정 확인에서는 1행만'],
            ['`dataFormat`', '`xml` 또는 `json` (필수)', '`json`'],
            ['`implYy`', '시행년도 (필수)', '올해와 내년'],
            ['`qualgbCd`', '자격구분: `T` 국가기술자격, `S` 국가전문자격 등', '`cert.qualgb_cd` (`T` 또는 `S`)'],
            ['`jmCd`', '종목코드 4자리', '담은 자격증 (예: 정보처리기사 1320)'],
        ], [2600, 4300, 3900]),
        p_spacer(),
        *java('코드 3-1. 요청 변수를 붙여 API를 부르는 부분 — `external/QualExamClient.java`의 request()', [request],
              fields=('http',)),
        p_dot('인증키는 `AppConfig.require(Setting.API_KEY)`로 환경변수나 `app.properties`에서 읽는다. 코드와 저장소에는 키 값이 없다.'),
        p_dot('요청 변수는 넣은 순서를 지키는 `LinkedHashMap`에 모은 뒤, 값마다 `URLEncoder.encode`로 인코딩해 `&`로 잇는다. '
              '인증키처럼 특수문자가 들어갈 수 있는 값도 그대로 전달된다.'),
        p_dot('서버 로그에 남기는 주소(`logUrl`)는 정규식으로 `serviceKey=****`로 가린다. 로그를 남에게 보여 줘도 키가 드러나지 않는다 '
              '(5장 코드 5-3의 로그).'),
        p_dot('JDK에 들어 있는 `HttpClient`로 부르고 15초 안에 응답이 없으면 그만둔다. 연결 실패와 시간 초과는 '
              '`ExternalApiException`(`UNAVAILABLE`)으로 바꿔, 화면에서 "잠시 후 다시 시도하세요"로 안내한다.'),
    ])

    api_text = (REPORT_DIR / 'api-response-1320-2026.json').read_text(encoding='utf-8').replace('\r\n', '\n')
    api_lines = api_text.rstrip('\n').split('\n')
    items_at = next(i for i, line in enumerate(api_lines) if line.strip() == '"items": [')
    first_end = next(i for i in range(items_at + 1, len(api_lines)) if api_lines[i].strip() == '},')
    items_end = next(i for i in range(first_end, len(api_lines)) if api_lines[i].strip() in ('],', ']'))
    item_count = len(json.loads(api_text)['body']['items'])
    response_block = (
        [[('GET ', KEYWORD), ('https://apis.data.go.kr/B490007/qualExamSchd/getQualExamSchdList', PLAIN)],
         [('    ?', PLAIN), ('serviceKey=****', ALERT),
          ('&numOfRows=50&pageNo=1&dataFormat=json&implYy=2026&qualgbCd=T&jmCd=1320', PLAIN)],
         []]
        + [json_segments(line) for line in api_lines[:first_end + 1]]
        + [note_line(f'… 같은 모양의 행 {item_count - 1}개 줄임 (원본 파일에 모두 있음)', 6)]
        + [json_segments(line) for line in api_lines[items_end:]])
    tpl.put(tpl.find('[JSON 응답 데이터 캡처]'), [
        p_body('아래는 정보처리기사(`jmCd=1320`)의 2026년 일정을 실제로 요청해 받은 응답이다 (2026-12-07). 요청 주소는 '
               '`QualExamClient`가 만드는 모양 그대로 적었고 인증키는 가렸다. 6행 중 첫 행만 두고 나머지는 줄였다.'),
        *code('코드 3-2. 요청 주소와 실제 JSON 응답 — `docs/report/api-response-1320-2026.json`', response_block),
        p_dot('`header.resultCode`가 `"00"`이면 정상이다. 인증키 오류나 호출 한도 초과는 HTTP 상태가 200이 아니고 모양도 '
              '`{"OpenAPI_ServiceResponse": {"cmmMsgHeader": {...}}}`로 다르다. 틀린 키를 직접 보내 HTTP 403, 코드 30이 오는 것을 확인했다.'),
        p_dot('날짜는 `"20260801"` 같은 8자리 문자열이다. 정해지지 않은 날짜는 `null`이 아니라 빈 문자열 `""`로 온다 '
              '(국가전문자격의 실기 칸 등).'),
        p_dot('응답에는 종목코드가 없다. 어느 자격증을 물었는지는 요청할 때 넣은 `jmCd`로 저장한다.'),
        p_dot('기사 시험은 한 회차가 두 행으로 오고, 두 행은 필기 원서접수 기간만 다르다. 큐넷과 견주어 보니 늦은 쪽 기간은 '
              '빈자리 추가접수였다 (1회: 정기 1.12–1.15, 빈자리 1.24–1.25).'),
    ])

    # 3.3 JSON 데이터 파싱
    parse = method('external/QualExamParser.java', 'public static Page parse(')
    read_item = method('external/QualExamParser.java', 'private static ExamSchedule readItem(')
    read_date = method('external/QualExamParser.java', 'static LocalDate readDate(')
    tpl.put(tpl.find('[JSON 파싱 코드 첨부]'), [
        *java('코드 3-3. 응답을 검사하고 일정 목록으로 바꾸는 부분 — `external/QualExamParser.java`의 parse()', [parse]),
        p_dot('Jackson의 `ObjectMapper.readTree`로 응답 전체를 `JsonNode` 트리로 읽고, `path()`로 필요한 값만 꺼낸다. `path()`는 '
              '키가 없어도 `null` 대신 빈 노드(`MissingNode`)를 돌려주므로, `NullPointerException` 없이 모양을 검사할 수 있다.'),
        p_dot('실패를 네 가지로 나눈다: 하루 한도 초과(`QUOTA_EXCEEDED`, 포털 코드 22), 인증키 문제(`KEY_REJECTED`, 20·30·31), '
              '일시 장애(`UNAVAILABLE`), 모양이 다른 응답(`BAD_RESPONSE`). 종류에 따라 화면 안내와 다시 부를 때까지 기다리는 시간이 달라진다.'),
        p_dot('응답이 `<`로 시작하면 XML 오류 응답으로 보고 `returnReasonCode`만 꺼낸다.'),
        *java('코드 3-4. 응답 한 행을 ExamSchedule로 옮기는 부분 — `external/QualExamParser.java`', [read_item, read_date]),
        p_dot('API 필드 이름(`docRegStartDt` 등)을 `ExamSchedule` record의 칸에 하나씩 옮긴다. `implSeq`는 숫자(`3`), '
              '`implYy`는 문자열(`"2026"`)로 와서 `readInt`가 둘 다 받는다.'),
        p_dot('날짜는 `uuuuMMdd` 형식에 `ResolverStyle.STRICT`를 붙여 읽는다. `20260231`처럼 없는 날짜는 오류가 된다. '
              '빈 문자열은 `null`(날짜 미정)로 바꾼다.'),
    ])

    fetch_table, schedule_table = mysql_results(REPORT_DIR / 'db-1320-2026.txt')
    db_block = (
        [note_line("-- exam_fetch: 받은 기록 (jm_cd = '1320')")]
        + ascii_table(*fetch_table, fetch_table[0])
        + [[], note_line("-- exam_schedule: 받은 일정 (jm_cd = '1320', impl_year = 2026), 열 일부")]
        + ascii_table(*schedule_table, ['row_no', 'impl_seq', 'doc_reg_start', 'doc_reg_end', 'doc_exam_start',
                                        'doc_exam_end', 'prac_exam_start', 'prac_exam_end']))
    tpl.put(tpl.find('[파싱 결과 캡처]'), [
        p_body('파싱한 6행을 `ScheduleDao.saveSuccess`(5장 기능 1)로 저장한 뒤 MySQL에서 조회한 결과다. `exam_schedule`은 열이 '
               '많아 접수와 시험 날짜 열만 옮겼다.'),
        *code('코드 3-5. 저장된 결과 — MySQL 조회 (`docs/report/db-1320-2026.txt`)', db_block),
        p_dot('`exam_fetch`에는 2026년을 6행 받았다는 기록과, 2027년을 받았지만 아직 0행이라는 기록이 따로 남는다. 받지 못한 것과 '
              '받았지만 아직 공고 전인 것을 구별하려고 둔 테이블이다.'),
        p_dot('JSON의 첫 행(접수 `"20260801"`–`"20260802"`)이 `row_no` 1에 `2026-08-01`, `2026-08-02` 날짜로 들어갔다. 둘째 행(정기 '
              '접수 7.20–7.23)은 `row_no` 2다.'),
        p_dot('DB의 행은 앱이 03:43에 받은 것이고 위 JSON은 07:56에 다시 부른 응답이다. 두 응답의 날짜는 같다.'),
    ])

    # 4.1 데이터베이스 및 테이블 설계
    tpl.put(t_db, [fill_table(tpl.els[t_db], [
        None,
        ['`cert`', '`jm_cd` PK, `name`, `qualgb_cd`(T·S), `grade`, `field_group`, `field`',
         '국가자격 613종목. 종목 목록 API로 한 번 받아 SQL 파일에 넣었다'],
        ['`goal`', '`owner_id` + `jm_cd` PK, `jm_cd` FK → `cert`, `added_at`', '방문자가 담은 자격증 (20개까지)'],
        ['`free_period`', '`period_id` PK, `owner_id`, `name`, `start_date`, `end_date`, `created_at`\n'
                          '고유 키(`owner_id`, `start_date`, `end_date`), CHECK 끝나는 날 ≥ 시작하는 날', '방문자별 비는 기간'],
        ['`exam_fetch`', '`jm_cd` + `impl_year` PK, `jm_cd` FK → `cert`, `succeeded_at`, `row_count`, `last_attempt_at`, `last_error`',
         '자격증·연도별로 언제 받았고 몇 행이었는지, 마지막 실패 종류'],
        ['`exam_schedule`', '`jm_cd` + `impl_year` + `row_no` PK, (`jm_cd`, `impl_year`) FK → `exam_fetch`, `impl_seq`, '
                            '`description`, 필기·실기의 접수·시험·발표 날짜 10칸', 'API에서 받은 일정 행 그대로'],
        ['`schedule_watch`', '`qualgb_cd` + `impl_year` PK, `total_count`, `checked_at`, `last_attempt_at`, `last_error`',
         '하루 1번 새 일정 확인에서 본 자격구분·연도별 전체 건수'],
    ], widths=[1900, 5000, 3900])])
    # 설명을 그림 앞에 둔다 (12.19). 4.1 표 아래 남은 자리를 글이 채운다.
    tpl.put(tpl.find('[ERD 또는 테이블 구조 이미지 첨부]'), [
        p_dot('`exam_fetch`를 따로 둔 이유: 일정이 0행일 때 "아직 받지 않음"과 "받았지만 공고 전"을 구별하고, 24시간 안에 받은 '
              '것은 다시 부르지 않기 위해서다 (`FetchPolicy`).'),
        p_dot('`row_no`는 API가 준 순서다. 같은 회차가 두 행으로 오므로 회차(`impl_seq`)만으로는 기본 키가 되지 않는다.'),
        p_dot('시험 단계(필기·실기, 국가전문자격의 1차·2차)와 겹침 결과는 저장하지 않고 화면을 만들 때 계산한다. 오늘 날짜에 따라 '
              '달라지는 값이기 때문이다.'),
        p_dot('`goal`과 `free_period`는 같은 방문자의 쿠키 ID(`owner_id`)로 묶이지만, 방문자 테이블이 없어 외래 키로 잇지 않았다.'),
        p_dot(f'제출하는 SQL 파일 하나를 실행하면 데이터베이스, 테이블 6개, 자격증 613개, 받아 둔 일정(자격증·연도 {fetch_pairs:,}개, '
              f'{schedule_rows:,}행)까지 만들어진다. 그래서 인증키가 없어도 주요 화면이 보인다.'),
    ] + media.figure(
        [('diagram-erd.png', 7.5)], '그림 4-1. ERD — sql/exam_finder.sql의 CREATE TABLE을 보고 그렸다'))

    fill_features(tpl, media, tests)
    fill_ai(tpl, tests, test_total, tests_ran_on, sample_count)
    fill_results(tpl, media, test_total)


def fill_features(tpl, media, tests):
    tpl.drop(tpl.find('본인이 구현한 핵심 기능을 3개 이상 작성한다.'))
    f1, f2, f3 = (tpl.find(f'기능 {n}. [기능명]') for n in (1, 2, 3))
    for f in (f1, f2, f3):
        tpl.expect(f + 1, ['기능 설명:', '처리 과정:', '관련 Servlet / JSP / Java 클래스:', '핵심 코드 및 설명:'])

    # 기능 1. 시험일정 받아 저장하기
    tpl.put(f1, [tpl.heading(f1, '기능 1. 시험일정 받아 저장하기')])
    tpl.put(f1 + 1, [tpl.labeled(f1 + 1, '자격증을 담거나 일정표를 열면, 그 자격증의 올해와 내년 일정을 시험일정 API에서 받아 '
                                         'MySQL에 저장한다. 24시간 안에 받은 일정은 다시 부르지 않고, 실패하면 예전 일정을 그대로 두고 '
                                         '실패 종류와 시각만 남긴다. 서버의 백그라운드 작업도 같은 메서드로 받는다.')])
    tpl.put(f1 + 2, [tpl.labeled(f1 + 2, keep_next=True)] + p_steps([
        '담기 뒤나 일정표를 열 때 `app.js`가 `POST /api/certs/{jmCd}/refresh`를 부르고, `CertApi`가 `ScheduleService.refresh`를 '
        '부른다. 올해와 내년을 한 해씩 `refreshYear`로 처리한다.',
        '`FetchPolicy.decide`가 `exam_fetch`의 기록을 보고 정한다: 24시간 안에 받았으면 `FRESH`(저장된 일정 사용), 실패한 뒤 10분이 '
        '안 지났으면 `WAIT_AFTER_FAILURE`, 아니면 `FETCH`. [다시 시도]와 백그라운드 작업은 언제나 `FETCH`다.',
        '`QualExamClient.fetchYear`가 한 페이지 50행씩 `totalCount`만큼 부르고, `QualExamParser`가 `ExamSchedule` 목록으로 바꾼다 (3장).',
        '`checkRows`가 요청한 연도가 아닌 행이나 너무 긴 설명이 없는지 본다. 일부만 저장하면 일정이 빠진 채 보이므로, 하나라도 '
        '이상하면 하나도 저장하지 않는다.',
        '`ScheduleDao.saveSuccess`가 한 트랜잭션으로 받은 기록 갱신 → 예전 행 삭제 → 새 행 저장을 한다.',
        '실패하면 `saveFailure`가 시각과 실패 종류만 남기고, 화면은 저장된 일정과 그 일정을 받은 시각을 그대로 보여 준다.',
    ]))
    tpl.put(f1 + 3, [tpl.labeled(f1 + 3, '`CertApi` → `ScheduleService`, `FetchPolicy` → `QualExamClient`, `QualExamParser` → '
                                         '`ScheduleDao`. 화면은 `CertServlet` + `cert.jsp`. 백그라운드는 `ScheduleWatcher`, `ScheduleFiller`.')])
    tpl.put(f1 + 4, [tpl.labeled(f1 + 4, keep_next=True)])
    save = method('dao/ScheduleDao.java', 'public void saveSuccess(')
    save = omit(save, 'ps.setString(1, jmCd);', 'ps.setTimestamp(5,', '값 5개를 ?에 넣는다')
    save = omit(save, 'ps.setString(1, jmCd);', 'ps.setInt(2, year);', 'jm_cd, impl_year를 넣는다')
    save = omit(save, 'int i = 1;', 'ps.setDate(i++', '한 행의 값 15개를 ?에 넣는다 (빈 날짜는 NULL)', extra=1)
    tpl.put(tpl.find('[관련 코드 캡처]', after=f1), [
        *java('코드 5-1. 받을지 정하고 받아 저장하기 — `service/ScheduleService.java`',
              [method('service/ScheduleService.java', 'public YearResult refreshYear('),
               method('service/ScheduleService.java', 'private YearResult fetchAndSave(')],
              fields=('dao', 'client')),
        p_dot('`refreshYear`는 `FetchPolicy.decide`의 결과를 `switch` 식으로 세 갈래로 나눈다. enum의 값을 하나라도 빠뜨리면 '
              '컴파일 오류가 나므로 경우를 놓치지 않는다.'),
        p_dot('받은 행이 0개여도 성공으로 저장한다(`NOT_ANNOUNCED`). 화면은 이것을 "2027년 일정이 아직 없습니다"로 보여 주고, '
              '받지 못한 것(실패)과 구별한다.'),
        p_dot('실패는 예외로 화면까지 올리지 않고 `YearResult`에 실패 종류를 담아 돌려준다. 그래서 한 해가 실패해도 다른 해의 일정은 보인다.'),
        *java('코드 5-2. 한 트랜잭션으로 저장하기 — `dao/ScheduleDao.java`의 saveSuccess() (값을 넣는 줄은 줄임)', [save]),
        p_dot('받은 기록 갱신, 예전 행 삭제, 새 행 저장을 `setAutoCommit(false)`로 묶는다. 도중에 실패하면 `rollback()`으로 모두 '
              '취소되어 예전 일정이 그대로 남는다.'),
        p_dot('받은 기록(`exam_fetch`)을 먼저 고치는 이유: 그 행이 잠겨서, 같은 자격증을 동시에 받는 다른 요청이 끝날 때까지 기다리게 된다.'),
        p_dot('`INSERT … AS new ON DUPLICATE KEY UPDATE`는 MySQL 8의 upsert 문법이다. 처음이면 행을 넣고, 있으면 받은 시각과 행 수만 '
              '고친다. 새 행은 `addBatch()`로 모아 `executeBatch()`로 한 번에 보낸다.'),
        *code('코드 5-3. 서버를 켰을 때 백그라운드 작업이 남긴 로그 (2026-12-07, 개발용 Tomcat, 시각·클래스·메시지만 남김)',
              server_log_lines()),
        p_dot('서버가 켜지고 10초 뒤 `ScheduleWatcher`가 자격구분·연도별 전체 건수를 1행짜리 요청(`numOfRows=1`)으로 확인했다. '
              '60초 뒤에는 `ScheduleFiller`가 아직 받지 않은 자격증·연도 8개를 받았다.'),
        p_dot('로그의 인증키는 `QualExamClient`가 가린 그대로 `****`이다.'),
    ])
    tpl.put(tpl.find('[실행 화면 캡처]', after=f1), media.figure(
        [('screen-cert.png', 6.5)],
        '그림 5-1. 자격증 일정표 (정보처리기사, 화면 위쪽) — 받은 일정을 1–12월 한 줄 일정표와 회차별 카드로 보여 준다') + [
        p_dot('"2026년 12월 7일 03:43에 받은 일정입니다"처럼 받은 시각을 쓴다. 실시간 값이 아니기 때문이다.'),
        p_dot('API가 큐넷과 다를 수 있는 날짜(실기 원서접수 기간, 최종 발표일)에는 "빈자리 추가접수까지 합친 기간일 수 있음", '
              '"종목에 따라 더 늦을 수 있음"을 붙였다.'),
        p_dot('화면 아래쪽(그림에서는 잘라 냄)의 2027년 칸은 "아직 없습니다 · 하루에 한 번 확인합니다 · 마지막 확인: 12월 7일 '
              '03:43"으로, 일정이 없는 것과 확인하지 못한 것을 구별한다.'),
    ])

    # 기능 2. 비는 기간 RESTful API
    tpl.put(f2, [tpl.heading(f2, '기능 2. 비는 기간 RESTful API')])
    tpl.put(f2 + 1, [tpl.labeled(f2 + 1, '비는 기간을 넣고(POST), 읽고(GET), 고치고(PUT), 지우는(DELETE) RESTful API다. 비는 기간 '
                                         '화면의 달력과 [고치기]·[지우기] 버튼이 `fetch`로 이 API를 부르고, 받은 JSON으로 목록을 다시 그린다.')])
    tpl.put(f2 + 2, [tpl.labeled(f2 + 2, keep_next=True)] + p_steps([
        '`app.js`가 `{"name", "startDate", "endDate"}` JSON을 `POST /api/periods`로 보낸다.',
        '`PeriodApi.doPost`가 본문을 JSON 객체로 읽고, 쿠키에서 방문자 ID(`Visitor.id`)를 꺼낸다.',
        '`PeriodService`가 `PeriodRules`로 날짜를 검사한다: 날짜 형식, 끝나는 날 ≥ 시작하는 날, 이미 끝난 기간이 아님, 366일 이하.',
        '`PeriodDao`가 저장한다. 같은 방문자가 같은 기간을 또 넣으면 DB의 고유 키 위반을 `409 Conflict`로 바꾼다.',
        '성공하면 `201 Created`, `Location` 헤더, 저장된 기간 JSON을 돌려준다. 검사에 걸리면 `400`과 '
        '`{"error": {"code", "message"}}`를 돌려주고, 화면은 그 `message`를 그대로 보여 준다.',
    ]))
    tpl.put(f2 + 3, [tpl.labeled(f2 + 3, '`PeriodApi`, `JsonServlet`(공통 JSON 입출력과 오류 응답) → `PeriodService`, `PeriodRules` → '
                                         '`PeriodDao`. 화면은 `PeriodsServlet` + `periods.jsp`, 동작은 `app.js`.')])
    tpl.put(f2 + 4, [tpl.labeled(f2 + 4, keep_next=True)])
    servlet_head = lines_between('rest/PeriodApi.java', '@WebServlet(', 'public class PeriodApi')
    period_api = (servlet_head + ['', '    // … doGet(목록과 하나 읽기)은 줄임', '']
                  + method('rest/PeriodApi.java', 'protected void doPost(', with_doc=True) + ['']
                  + method('rest/PeriodApi.java', 'protected void doPut(', with_doc=True) + ['']
                  + method('rest/PeriodApi.java', 'protected void doDelete(', with_doc=True) + ['}'])
    tpl.put(tpl.find('[관련 코드 캡처]', after=f2), [
        *java('코드 5-4. 주소 하나에 HTTP 메서드별 처리 — `rest/PeriodApi.java`', [period_api], fields=('service',)),
        p_dot('한 서블릿이 `/api/periods`(목록)와 `/api/periods/*`(하나)를 함께 맡고, HTTP 메서드마다 `doGet`·`doPost`·`doPut`·'
              '`doDelete`를 따로 구현했다.'),
        p_dot('`respond(resp, () -> {...})`는 람다 안에서 던진 예외를 상태 코드로 바꾸는 공통 메서드다 (`JsonServlet`): 입력 오류 400, '
              '없음 404, 중복 409, 그 밖의 오류 500. 그래서 각 메서드에는 성공하는 흐름만 쓴다.'),
        p_dot('주소의 번호는 `[1-9][0-9]{0,9}`일 때만 받는다. `/api/periods/abc`는 404다. 다른 방문자의 기간은 `ownerId`가 달라 '
              '찾지 못하므로 고치거나 지울 수 없다 (404).'),
        *java('코드 5-5. 날짜 검사 — `service/PeriodRules.java`의 checkRange()',
              [method('service/PeriodRules.java', 'private static DateRange checkRange(')]),
        p_dot('비는 기간 추가와 시험 찾기의 기간 검사가 이 규칙을 함께 쓴다. 오류마다 코드(`INVALID_PERIOD` 등)와 사용자에게 보여 줄 '
              '문장을 함께 던지고, `JsonServlet`이 400 응답으로 바꾼다.'),
        *code('코드 5-6. 실제로 부른 요청과 응답 (2026-12-07, 개발용 Tomcat) — `docs/report/rest-periods.txt`',
              rest_log_lines(REPORT_DIR / 'rest-periods.txt')),
        p_dot('추가는 `201`과 새 주소(`Location`), 지우기는 본문 없는 `204`로 답한다. 지운 뒤 같은 주소는 `404`다.'),
        p_dot('끝나는 날이 시작하는 날보다 빠르면 `400`과 `INVALID_PERIOD`가 온다. 화면은 이 `message`를 입력칸 근처에 보여 준다.'),
    ])
    # 설명을 그림 앞에 둔다 (12.19). 코드 5-6 아래 남은 자리에 그림이 들어가지 않는다.
    tpl.put(tpl.find('[실행 화면 캡처]', after=f2), [
        p_dot('시작하는 날과 끝나는 날을 차례로 누르면 그 사이를 칠하고 일수를 보여 준다. 넣어 둔 기간은 옅은 띠로 보이고, 지난 날은 '
              '누를 수 없다 (그림 5-2).'),
        p_dot('키보드와 화면 읽기 프로그램을 쓰는 사람을 위해 옆에 날짜 입력칸을 두었고, 달력과 입력칸은 서로 따라 바뀐다.'),
        p_dot('넣은 기간 목록의 [고치기]는 `PUT`, [지우기]는 `DELETE`를 부른다.'),
    ] + media.figure(
        [('screen-periods.png', 6.2)], '그림 5-2. 비는 기간 화면 — 달력으로 기간을 고르고, 넣은 기간을 고치거나 지운다'))

    # 기능 3. 겹치는 시험 찾기
    tpl.put(f3, [tpl.heading(f3, '기능 3. 겹치는 시험 찾기 (내 시험)')])
    tpl.put(f3 + 1, [tpl.labeled(f3 + 1, '담은 자격증의 모든 시험 단계(예: 2026년 41회 필기)를 비는 기간과 견주어, 시험 기간과 '
                                         '겹치는 날을 센다. 비는 기간이 남은 시험 기간을 모두 덮으면 "내내 비어 있음", 하루 이상 겹치면 '
                                         '"일부 겹침"이다. 결과는 원서접수가 급한 순서로 첫 화면에 보여 준다.')])
    tpl.put(f3 + 2, [tpl.labeled(f3 + 2, keep_next=True)] + p_steps([
        '`HomeServlet`(화면)이나 `MatchApi`(`GET /api/matches`)가 `MatchService`를 부른다.',
        '저장된 일정을 `ExamStages`가 시험 단계로 바꾼다. 기술자격은 한 행을 필기·실기 두 단계로, 전문자격은 `description`의 '
        '"37회 2차"에서 차수를 꺼내 한 단계로 만든다. 접수 기간만 다른 두 행은 한 단계로 묶는다.',
        '`ExamMatcher.freeSpans`가 지난 기간을 빼고, 서로 겹치거나 이어지는 비는 기간을 하나로 합친다. 합치지 않으면 두 기간에 걸친 '
        '시험이 "일부 겹침" 두 개로 보여 "내내 비어 있음"을 놓친다.',
        '`ExamMatcher.overlap`이 시험 단계마다 겹치는 날을 계산한다 (코드 5-7).',
        '`RegistrationStatus`가 원서접수 상태(접수 중, 접수 예정 · n일 뒤 시작, 접수 끝 등)를 정하고, 접수가 급한 순서로 정렬한다. '
        '접수가 끝난 시험은 접어 둔다.',
    ]))
    tpl.put(f3 + 3, [tpl.labeled(f3 + 3, '`HomeServlet` + `home.jsp`, `MatchApi` → `MatchService` → `ExamStages`, `ExamMatcher`, '
                                         '`RegistrationStatus`')])
    tpl.put(f3 + 4, [tpl.labeled(f3 + 4, keep_next=True)])

    matches = json.loads((REPORT_DIR / 'rest-matches.json').read_text(encoding='utf-8'))
    first_match = json.dumps({'today': matches['today'], 'items': matches['items'][:1]}, ensure_ascii=False, indent=2)
    # 안에 다른 괄호가 없는 짧은 괄호는 한 줄로 모은다. 값은 그대로다.
    first_match = re.sub(r'[\[{]\n[^\[\]{}]{1,80}?\n *[\]}]',
                         lambda m: re.sub(r'\s*\n\s*', ' ', m.group()), first_match)
    match_lines = first_match.split('\n')
    close_item = max(i for i, line in enumerate(match_lines) if line == '    }')
    match_block = ([[('GET ', KEYWORD), ('/exam-finder/api/matches', PLAIN)], []]
                   + [json_segments(line) for line in match_lines[:close_item + 1]]
                   + [note_line(f'… 같은 모양 {len(matches["items"]) - 1}개 줄임', 4)]
                   + [json_segments(line) for line in match_lines[close_item + 1:]])
    tpl.put(tpl.find('[관련 코드 캡처]', after=f3), [
        *java('코드 5-7. 시험 기간과 비는 기간이 겹치는 날 — `service/ExamMatcher.java`의 overlap()',
              [method('service/ExamMatcher.java', 'static Optional<Overlap> overlap(')]),
        p_dot('시험 기간 중 이미 지난 날은 빼고(`later(exam.start(), today)`) 남은 날만 견준다.'),
        p_dot('두 기간이 겹치는 부분은 "늦은 시작일 ~ 이른 종료일"이고, 시작일이 종료일보다 늦지 않을 때만 겹친다. 날 수는 시작일과 '
              '종료일을 모두 넣어 센다 (`PeriodRules.days` = 날짜 차이 + 1).'),
        p_dot('합친 비는 기간끼리는 떨어져 있으므로, 겹친 날 수의 합이 남은 시험 기간의 날 수와 같으면 한 기간이 모두 덮은 것이다 → '
              '`FULL`(내내 비어 있음).'),
        *code('코드 5-8. 같은 결과를 JSON으로 — `GET /api/matches`의 첫 항목 (`docs/report/rest-matches.json`)', match_block),
        p_dot('제과기능사 41회 필기(12.21–12.23)가 겨울방학(12.21–2.28) 안에 모두 들어 `FULL`, 3일이다. 원서접수(12.15–12.16)는 아직 '
              '시작 전이라 `UPCOMING`이다.'),
    ])
    tpl.put(tpl.find('[실행 화면 캡처]', after=f3), [
        p_body('실행 화면은 1.3의 그림 1-2(첫 화면 "내 시험")다. 위 JSON과 같은 세 시험이 원서접수가 급한 순서로 보인다.'),
    ])

    # 기능 4. 시험 찾기 — 양식의 "※ 추가 기능은 동일한 형식으로 작성한다."에 따라 기능 3과 같은 글머리로 만든다
    feature4 = [tpl.heading(f3, '기능 4. 비는 기간으로 시험 찾기', copy=True),
                tpl.labeled(f3 + 1, '비는 기간 하나를 고르면 613종목 전체에서 그 기간에 시험이 있는 자격증만 분야별로 보여 준다. '
                                    '분야와 이름으로 더 좁힐 수 있고, [담기]를 누르면 고른 기간도 비는 기간으로 함께 저장된다.'),
                tpl.labeled(f3 + 2, keep_next=True)] + p_steps([
        '`CertsServlet`(화면)이나 `GET /api/certs?from=…&to=…`(`CertApi`)가 `CertService.list`를 부른다.',
        '`CertService`가 기간을 `PeriodRules.optionalRange`로 검사하고, 분야·이름 조건에 맞는 자격증의 저장된 일정을 '
        '`StoredSchedules.readAll`로 한 번에 읽는다.',
        '`ExamFinder.find`가 고른 기간을 비는 기간 하나로 보고 `ExamMatcher.match`를 그대로 쓴다. 기능 3과 같은 규칙으로 판정하므로 '
        '두 화면의 결과가 어긋나지 않는다.',
        '접수가 끝난 시험은 따로 모으고, 나머지는 자격증별로 묶는다.',
        '기간에 든 해 중 일정을 한 번도 받지 못한 자격증 수, 연도별로 일정이 나온 자격증 수, 견준 일정을 받은 가장 이른·늦은 '
        '시각을 함께 돌려준다. 화면은 이것으로 "613개 중 56개뿐입니다", "…에 받은 일정으로 찾았습니다"를 쓴다.',
    ]) + [
        tpl.labeled(f3 + 3, '`CertsServlet` + `certs.jsp`, `CertApi` → `CertService` → `ExamFinder`, `ExamMatcher`, `PeriodRules`'),
        tpl.labeled(f3 + 4, keep_next=True),
        *java('코드 5-9. 고른 기간으로 시험 찾기 — `service/ExamFinder.java`의 find()',
              [method('service/ExamFinder.java', 'public static Result find(')]),
        p_dot('고른 기간을 이름이 `PICKED`인 비는 기간 하나로 만들어 `ExamMatcher.match`에 넘긴다.'),
        p_dot('`LinkedHashMap`으로 자격증별로 묶어, `match`가 정한 급한 순서를 그대로 지킨다.'),
        p_dot('기간이 이미 시작했으면 올해부터 본다. 일정을 받지 않는 해(올해·내년 밖)는 `unsupportedYears`로 알려 화면에 안내한다.'),
    ] + media.figure([('screen-finder.png', 6.5)],
                     '그림 5-3. 시험 찾기 — 겨울방학을 고르면 그 기간에 시험이 있는 자격증 68개를 분야별로 보여 준다') + [
        p_dot('"12월 6일 09:30 – 12월 7일 07:51에 받은 일정으로 찾았습니다"처럼 견준 일정을 받은 때를 쓴다.'),
        p_dot('2027년 일정이 나온 자격증이 613개 중 56개뿐이라는 안내를 노란 칸으로 보여 준다. 결과가 적은 까닭이 "시험이 없어서"가 '
              '아니라 "아직 공고 전"일 수 있기 때문이다.'),
        p_dot('오른쪽 "담은 자격증"에서 바로 빼거나, 목록의 [담기]로 바로 담을 수 있다.'),
    ]
    tpl.put(tpl.find('※ 추가 기능은 동일한 형식으로 작성한다.'), feature4)


def rest_log_lines(path):
    """> 요청, < 응답 형식의 기록을 색칠한다."""
    out = []
    for line in path.read_text(encoding='utf-8').replace('\r\n', '\n').rstrip('\n').split('\n'):
        if not line:
            out.append([])
            continue
        arrow, rest = line[:2], line[2:]
        if rest.startswith('{"items": [') and display_width(line) > 100:
            # 목록 응답은 한 줄이 본문 폭을 넘으므로 항목마다 줄을 나눈다 (글자와 순서는 그대로)
            items = json.loads(rest)['items']
            out.append([(arrow, GRAY)] + json_segments('{"items": ['))
            for k, item in enumerate(items):
                tail = ',' if k < len(items) - 1 else ''
                out.append([(arrow + '  ', GRAY)] + json_segments(json.dumps(item, ensure_ascii=False) + tail))
            out.append([(arrow, GRAY)] + json_segments(']}'))
            continue
        segs = [(arrow, GRAY)]
        method_match = re.match(r'(GET|POST|PUT|DELETE) (.*)', rest)
        status = re.match(r'(\d{3})(.*)', rest)
        if rest.startswith('{'):
            segs += json_segments(rest)
        elif method_match:
            segs += [(method_match.group(1) + ' ', KEYWORD), (method_match.group(2), PLAIN)]
        elif status:
            segs += [(status.group(1), OK_STATUS if status.group(1).startswith('2') else ALERT), (status.group(2), PLAIN)]
        else:
            segs.append((rest, PLAIN))
        out.append(segs)
    return out


# 이 프로젝트 대화의 첫 지시 (2026-12-05). 원문 그대로이고, 지난 과제 폴더의 전체 경로만 줄였다.
FIRST_PROMPT = [
    '웹프로그래밍 기말 프로젝트를 시작한다. 먼저 `CLAUDE.md`(과제용 지침), `docs/ASSIGNMENT.md`(과제 원문), '
    '`docs/보고서 양식.md`를 읽어줘. 사용자와는 한국어로만 대화한다.',
    '지금 정해지지 않은 것: 주제, 만든 뒤에 쓸 사람과 상황, 사용 흐름, 마감, 배점.',
    '**1. 이번 첫 답변: 질문까지만**',
    '- 설계나 코드를 시작하지 말고, 주제를 정하는 데 필요한 것을 몇 가지만 물어봐줘(마감과 배점 포함).',
    '- 답을 들은 뒤 주제 후보 3개를 추천해줘. 후보마다 쓸 수 있는 외부 API, 핵심 기능, 어려운 점, 마감까지 가능한지 '
    '알려줘. 추천 하나와 이유도 말해줘.',
    '**2. 사용자가 주제를 고른 뒤: `PLAN.md`만 작성(코드는 쓰지 않기)**',
    '- 개발 환경과 코드 구조는 지난 과제 폴더 `…\\웹프로그래밍 과제`의 `README.md`, `pom.xml`, `src`를 읽고 맞추기. '
    '그 폴더는 제출할 과제이므로 읽기만 하고 수정하지 않기',
    '- 화면 목록, 테이블과 고유 키, 요청별 데이터 흐름',
    '- 외부 Open API: 공식 문서에서 요청 변수, 응답 필드, 호출 한도, 데이터 갱신 주기 확인',
    '- 우리 서비스의 REST API: 주소, GET/POST/PUT/DELETE, 요청과 응답 JSON',
    '- 교수님 PC에서 압축파일과 SQL 파일만으로 실행하는 방법',
    '- 보고서 양식의 각 항목을 어떤 화면과 코드로 채울지 표로 정리',
    '- 마감부터 거꾸로 잡은 단계별 일정. 마지막 이틀은 보고서와 제출 점검용',
    '- 첫 단계는 Eclipse에서 실행되고 화면, Servlet, MySQL, REST API를 한 번씩 거치는 가장 작은 기능',
    '설계를 마치면 멈추고, 사용자가 정해야 할 핵심 결정 세 가지를 쉬운 말로 설명해줘. 구현은 사용자가 시작하라고 '
    '말한 뒤에 한 단계씩 한다.',
]


def fill_ai(tpl, tests, test_total, tests_ran_on, sample_count):
    _, _, _, _, _, _, t_ai = tpl.tables()
    tpl.put(t_ai, [fill_table(tpl.els[t_ai], [
        None,
        ['Claude Code (Anthropic, 데스크톱 앱)',
         '주제 후보 비교, 설계 문서(`PLAN.md`) 작성, 실제 API 응답 확인, Java·JSP·SQL 코드와 테스트 작성, 오류 원인 찾기, '
         '보고서 그림과 이 초안 작성. 단계마다 설계를 먼저 보고 동의한 뒤 진행했다.'],
    ], widths=[3000, 7800])])  # 다른 AI 도구는 쓰지 않았다 (12.7 사용자 답). 양식의 빈 둘째 줄은 뺀다

    c1 = tpl.find('사례 1. 요구사항 분석 및 설계')
    c2 = tpl.find('사례 2. 코드 생성 및 API 연동')
    c3 = tpl.find('사례 3. 오류 해결 및 테스트')
    tpl.expect(c1 + 1, ['사용한 프롬프트:', 'AI의 제안 내용:', '실제 프로젝트 반영 내용:'])
    tpl.expect(c2 + 1, ['사용한 프롬프트:', 'AI가 생성한 코드:', '코드의 주요 동작 원리:'])
    tpl.expect(c3 + 1, ['발생한 오류:', 'AI에게 질문한 내용:', 'AI가 제안한 해결 방법:', '실제 해결 결과:'])
    tpl.put(c1 + 1, [tpl.labeled(c1 + 1, keep_next=True),
                     p_quote('첫 설계 요청: 지난 과제를 하던 Claude Code 대화에 기말 과제 안내문을 붙여 넣고 “이게 기말과제인데, '
                             '어떻게 새대화를 하면 될까?”라고 물었다. 그 대화의 AI가 과제 폴더를 만들고 새 대화에 보낼 첫 지시를 '
                             '써 주었고, 내가 “네, 열어 줘”라고 하자 이 프로젝트의 대화가 아래 지시로 시작했다. 앞의 배경 설명은 '
                             '빼고 지시 부분만 옮긴다 (폴더 경로는 줄임).'),
                     *p_prompt(FIRST_PROMPT),
                     p_quote('주제 후보 3개를 받은 뒤: “자격시험 찾기로”'),
                     p_quote('설계와 API 확인(0단계)을 마친 뒤: “기사 시험 뿐만이 아니라, 국가 공안 자격증까지 다룰 수는 없을까? 또한, 지금 당장은 일정이 '
                             '나오지 않았으니 어쩔 수 없다고 하더라도, 일정이 나오면 바로 업데이트 될 수 있게는 못하나?”')])
    tpl.put(c1 + 2, [tpl.labeled(c1 + 2, '같은 시험일정 API에 `qualgbCd=S`를 넣어 국가전문자격(공인중개사 등 100종목)도 받을 수 있음을 '
                                         '실제 호출로 확인했다. 국가공인 민간자격(SQLD, 한국사 등)은 Open API가 없고 1년에 한 번 올라오는 '
                                         'CSV 파일뿐이라 자동으로 반영하기 어렵다고 알렸다. 새 일정을 알려 주는 기능은 API에 없으므로, '
                                         '`numOfRows=1`로 자격구분별 `totalCount`만 1시간마다 확인하는 방법(하루 48번)을 제안했다.')])
    tpl.put(c1 + 3, [tpl.labeled(c1 + 3, '내 결정 “둘 다 넣되, 새로운 일정은 하루단위로 업데이트 해도 될 듯해”에 따라 국가전문자격 '
                                         '100종목을 더해 613종목을 다루고 민간자격은 뺐다. 새 일정 확인은 하루 1번으로 줄여 '
                                         '`ScheduleWatcher`로 만들었다 (`PLAN.md` 6.5, 12장 결정 2·4).')])

    tpl.put(c2 + 1, [tpl.labeled(c2 + 1, '“3단계 시작” — 단계별 설계(`PLAN.md` 13장)를 승인해 둔 뒤 단계를 시작할 때 쓴 말이다. 그 '
                                         '단계에서 할 일(일정 받기, 저장, 일정표)은 `PLAN.md`에 미리 적혀 있었다.')])
    tpl.put(c2 + 2, [tpl.labeled(c2 + 2, '`QualExamClient`(요청), `QualExamParser`(JSON 파싱과 포털 오류 코드 구분), `ScheduleDao`(한 '
                                         '트랜잭션 저장), `FetchPolicy`(24시간 규칙), `ScheduleService`, `ScheduleWatcher`와 테스트 32개'
                                         '(`QualExamParserTest` 10, `FetchPolicyTest` 8, `ExamStagesTest` 8, `ScheduleWatcherTest` 6). '
                                         '주요 코드는 코드 3-1, 3-3, 5-1, 5-2다.')])
    tpl.put(c2 + 3, [tpl.labeled(c2 + 3, '요청 → 파싱 → 검사 → 한 트랜잭션 저장의 흐름은 3장과 5장 기능 1에 적었다. 파싱 테스트는 '
                                         '0단계에서 실제로 받아 저장한 응답 파일을 입력으로 써서, 인증키 없이도 정상·0건·키 오류·한도 초과 '
                                         '응답을 모두 확인할 수 있게 했다.')])

    tpl.put(c3 + 1, [tpl.labeled(c3 + 1, '6단계에서 교수님 환경처럼 새 Eclipse 워크스페이스에 제출용 압축파일을 가져와 Run on Server를 '
                                         '누르자, 콘솔에 "기본 클래스 org.apache.catalina.startup.Bootstrap을(를) 찾거나 로드할 수 '
                                         '없습니다"가 나오고 Tomcat이 뜨지 않았다.')])
    tpl.put(c3 + 2, [tpl.labeled(c3 + 2, '“run 했을 때, 부트스트랩을 찾거나 로드 할 수 없음”')])
    tpl.put(c3 + 3, [tpl.labeled(c3 + 3, '처음에는 Tomcat 설치 폴더로 `bin`을 골랐다가 고친 것 때문에 설정이 꼬였다고 추측했지만, 서버를 '
                                         '지우고 다시 만들어도 같아서 틀린 추측이었다. 다시 살펴 Eclipse가 만든 Tomcat 실행 설정(launch '
                                         'configuration)의 Classpath에 `bootstrap.jar`와 `tomcat-juli.jar`가 빠져 있는 것을 찾았고, '
                                         'Classpath → User Entries → Add External JARs로 Tomcat `bin`의 두 jar를 넣으라고 안내했다.')])
    tpl.put(c3 + 4, [tpl.labeled(c3 + 4, '두 jar를 넣은 뒤 Tomcat이 8080에서 떴고 모든 화면과 API가 열렸다. 교수님 PC에서도 생길 수 '
                                         '있어 README에 "실행이 안 될 때"를 새로 쓰고, 서버를 만들 때 `bin`이 아닌 Tomcat 폴더를 고르라는 '
                                         '안내를 더했다.')])

    matcher_tests = tests.get('ExamMatcherTest', 0)
    parser_tests = tests.get('QualExamParserTest', 0)
    tpl.put(tpl.find('[주요 코드 및 설명 작성]'), [
        p_subhead('① 선정한 코드 2개'),
        p_dot('`ExamMatcher.overlap` (코드 5-7): 이 서비스의 핵심 결과인 "겹치는 날"을 계산한다. 날짜 경계에서 하루만 틀려도 결과가 '
              '바뀌어 가장 꼼꼼히 확인해야 했다.'),
        p_dot('`QualExamParser.parse` (코드 3-3): 외부 API의 정상 응답과 여러 오류 응답을 구별한다. 잘못 구별하면 키 문제를 "일정 없음"으로 '
              '보여 주게 된다.'),
        p_subhead('② 주요 구문과 동작 원리'),
        p_title('표 6-1. `ExamMatcher.overlap`의 주요 구문'),
        new_table([
            ['구문', '동작 원리'],
            ['`exam.end().isBefore(today)` → `Optional.empty()`', '이미 끝났거나 날짜가 비어 있는 시험은 판정하지 않는다. 결과가 없을 '
                                                                  '수 있음을 `null`이 아닌 `Optional`로 알려, 부르는 쪽이 빠뜨리지 않게 한다.'],
            ['`later(exam.start(), today)`', '오늘보다 앞선 날은 겹치는 날로 세지 않는다.'],
            ['`later(from, span.start())`\n`earlier(to, span.end())`', '두 기간의 겹치는 부분 = 늦은 시작일 ~ 이른 종료일. 시작일이 '
                                                                       '종료일보다 늦으면(`isAfter`) 겹치지 않는다.'],
            ['`PeriodRules.days(start, end)`', '`ChronoUnit.DAYS.between(start, end) + 1`. 시작일과 종료일을 모두 넣어, 같은 날이면 1일이다.'],
            ['`days == PeriodRules.days(from, to)`', '합친 비는 기간끼리는 떨어져 있으므로, 합이 같으면 한 기간이 남은 시험 기간을 모두 '
                                                     '덮은 것이다 → `FULL`. 아니면 `PARTIAL`.'],
        ], [3800, 7000]),
        p_spacer(),
        p_title('표 6-2. `QualExamParser.parse`의 주요 구문'),
        new_table([
            ['구문', '동작 원리'],
            ['`text.startsWith("<")`', 'XML로 온 포털 오류에서 `returnReasonCode`만 꺼낸다.'],
            ['`root.path("OpenAPI_ServiceResponse")`\n`.path("cmmMsgHeader")`', '`path()`는 키가 없으면 `MissingNode`를 돌려준다. 포털 '
                                                                               '오류 모양일 때만 `isMissingNode()`가 거짓이 된다.'],
            ['`portalError(code, httpStatus)`', '코드 22 → 하루 한도 초과, 20·30·31 → 인증키 문제, 그 밖 → 일시 장애로 나눈다.'],
            ['`!"00".equals(resultCode)`', '정상 응답의 모양이어도 `resultCode`가 `00`이 아니면 실패로 본다.'],
            ['`itemNodes(bodyNode.path("items"))`', '배열, 객체 하나, 빈 문자열을 모두 목록으로 바꾼다. 실제 응답은 배열이지만 모양이 '
                                                    '바뀌어도 읽게 했다 (아직 본 적 없는 경우를 가정한 것).'],
        ], [4100, 6700]),
        p_spacer(),
        p_subhead('③ 정상적으로 동작하는지 확인한 방법'),
        p_title('표 6-3. 확인한 방법과 결과'),
        new_table([
            ['확인한 방법', '결과'],
            [f'`mvn package`로 전체 테스트 실행 ({tests_ran_on})',
             f'테스트 {test_total}개 모두 통과. 겹침 판정 `ExamMatcherTest` {matcher_tests}개, 응답 파싱 `QualExamParserTest` '
             f'{parser_tests}개 포함'],
            ['손으로 계산한 예와 경계값을 테스트로',
             '4단계 설계에서 손으로 계산한 예(정보처리기사 1회 필기와 겨울방학 28일 일부 겹침 등)를 기대값으로 썼다. 경계값은 테스트 이름이 '
             '규칙을 그대로 말한다: `마지막_날과_시험_첫날이_같으면_1일_겹침`, `하루_앞에서_끝나면_겹치지_않는다`'],
            ['실제 API 응답을 테스트 입력으로',
             f'직접 받아 저장한 응답 {sample_count}개(`src/test/resources/samples/`): 정상, 0건, 틀린 키(HTTP 403), 국가전문자격, '
             '2027년 일정'],
            ['큐넷 일정과 비교 (2026-12-06)', '정보처리기사·공인중개사의 시험 기간과 필기 날짜는 같았다. 실기 원서접수 기간과 최종 '
                                            '발표일은 달라 화면에 "~일 수 있음"을 붙였다'],
            ['제출물만으로 실행 (2026-12-07)', '새 Eclipse 워크스페이스와 빈 DB에서 압축파일과 SQL 파일만으로 모든 화면과 API가 열렸다 '
                                               '(사례 3의 오류를 고친 뒤)'],
        ], [3800, 7000]),
        p_spacer(),
        p_subhead('④ 직접 수정하거나 개선한 내용'),
        p_dot('화면을 써 보고 “[다시 시도]가 무엇인지 … 비는 기간 기능을 사용할 때에 직관적으로 할 수 있게끔 달력의 형태로 만드는 게 '
              '좋겠어 … 한 번에 할 수 있게끔 하는 게 좋겠어”라고 요청해, [다시 시도]는 언제나 새로 받게 고치고, 비는 기간을 달력으로 '
              '고르게 하고, 시험 찾기에서 기간을 고르고 바로 담을 수 있게 바꿨다.'),
        p_dot('“하루 호출 한도를 아끼는 것보다 정확한 정보를 제공하는 것이 중요해”라는 판단에 따라, 하루 700개까지 모든 종목을 나눠 받는 '
              '`ScheduleFiller`를 더해 담지 않은 자격증도 기간으로 거를 수 있게 했다.'),
    ])


def fill_results(tpl, media, test_total):
    i_built = tpl.find('최종적으로 구현한 기능')
    i_feature = tpl.find('프로젝트의 주요 특징')
    i_use = tpl.find('실제 활용 가능성')
    tpl.put(i_built, [tpl.labeled(i_built, '1.2의 다섯 기능(내 시험, 비는 기간 관리, 시험 찾기, 자격증 담기와 일정 받기, 자격증 '
                                            '일정표)을 모두 구현했다. 화면 4개, RESTful API 4종(`/api/periods`, `/api/goals`, '
                                            f'`/api/certs`, `/api/matches`), 백그라운드 작업 2개, 테스트 {test_total}개다.',
                                  label='최종적으로 구현한 기능:')])
    tpl.put(i_feature, [tpl.labeled(i_feature, label='프로젝트의 주요 특징:', keep_next=True),
                        p_dot('시험이 아니라 "내가 비는 기간"에서 출발해 볼 수 있는 시험을 찾는다.', indent=720),
                        p_dot('보여 주는 값이 사실과 맞도록 했다: 일정을 받은 시각을 함께 쓰고, 2027년 일정이 아직 없는 것을 "겹치는 '
                              '시험 없음"과 구별하며, API가 큐넷과 다를 수 있는 날짜에는 주의 문구를 붙였다.', indent=720),
                        p_dot('외부 API가 멈추거나 인증키가 없어도 저장된 일정으로 동작한다. SQL 파일에 받아 둔 일정이 들어 있어 '
                              '교수님 PC에서도 바로 볼 수 있다.', indent=720),
                        p_dot('휴대폰처럼 좁은 화면에서도 가로로 넘치지 않는다 (그림 7-1).', indent=720)])
    tpl.put(i_use, [tpl.labeled(i_use, '방학이나 휴가처럼 시간이 정해진 사람이 그 기간에 볼 수 있는 시험을 찾는 데 바로 쓸 수 있다. '
                                       '다만 API는 사람마다의 시험일이 아니라 시험 기간을 주므로 "응시 가능"이 아니라 "겹침"으로만 '
                                       '알려 준다. 실기 원서접수 기간은 정기 접수와 빈자리 추가접수가 합쳐져 오므로, 실제 접수는 큐넷에서 '
                                       '확인해야 한다. 지금은 내 PC에서만 실행하고 공개 배포는 하지 않았다.',
                                label='실제 활용 가능성:')])
    tpl.put(tpl.find('[최종 서비스 화면 캡처]'), media.figure(
        [('screen-home-mobile.png', 2.45), ('screen-periods-mobile.png', 2.45)],
        '그림 7-1. 휴대폰 화면 (폭 375px, 위쪽) — 왼쪽: 내 시험, 오른쪽: 비는 기간'))

    # 7.2 소감: 사용자가 고르고 쓴 글 (12.7). 마지막 항목은 사용자의 문장을 뜻은 두고 다듬은 것이다.
    reflections = {
        '새롭게 학습한 기술':
            'RESTful API를 직접 설계하고 만들었다. 한 주소(`/api/periods`)에서 GET·POST·PUT·DELETE로 조회·추가·수정·삭제를 '
            '나누고, 결과를 상태 코드(201 만듦, 204 지움, 404 없음, 409 같은 날짜의 기간이 이미 있음)로 알리는 방법을 익혔다. '
            '화면은 `fetch`로 이 API를 부른다. 또 서버가 켜져 있는 동안 스스로 도는 백그라운드 작업(하루 1번 새 일정 확인, '
            '1시간마다 나눠 받기)과, 실제로 받은 API 응답을 입력으로 쓰는 JUnit 테스트를 만들었다.',
        '개발 과정에서 가장 어려웠던 부분':
            '외부 API가 주는 정보의 한계를 다루는 일이었다. 2027년 일정은 대부분 아직 나오지 않아 "겹치는 시험 없음"과 '
            '"아직 일정 없음"을 구별해 보여 줘야 했다. 실기 원서접수 기간은 빈자리 추가접수까지 합쳐져 와서 큐넷과 달랐는데, '
            'API 값은 고칠 수 없으므로 화면에 "~일 수 있음"을 붙이고 일정을 받은 시각을 함께 보여 주었다.',
        'AI를 활용하면서 느낀 점':
            'AI는 최선의 선택을 하지만, 그 선택은 어디까지나 사용자가 제공한 정보 안에서 이루어진다는 점을 깨달았다. '
            'AI가 알지 못하는 외부의 정보를 사용자가 가져오면, 단순히 프롬프트를 입력하는 것보다 뛰어난 결과물을 만들 수 있다.',
    }
    for text, content in reflections.items():
        i = tpl.find(text)
        tpl.put(i, [tpl.labeled(i, content, label=text + ':')])


# ── 문서 만들기 ───────────────────────────────────────────

def use_hangul_font(styles):
    """
    양식의 글꼴 지정을 지난 과제 보고서와 똑같이 고친다.

    양식은 한글 글꼴(eastAsia)까지 Calibri로 적혀 있는데 Calibri에는 한글이 없다. 그대로 두면 Word가 바탕체로
    바꿔 보여 주고, 한글과 영문 사이도 저절로 벌린다. 한워드는 고딕으로 바꿔 보여 줘서 한워드에서는 드러나지 않는다.
    """
    fixed, fonts = re.subn(r'w:eastAsia="Calibri"', 'w:eastAsia="맑은 고딕"', styles)
    fixed, spacing = re.subn(r'(<w:pPrDefault>\s*<w:pPr>)', r'\1<w:autoSpaceDE w:val="0"/><w:autoSpaceDN w:val="0"/>', fixed)
    if not fonts or spacing != 1:
        raise SystemExit('양식의 styles.xml에서 고칠 글꼴이나 문단 기본값을 찾지 못함')
    return fixed


LEFTOVERS = ['(여기에 작성)', '캡처]', '첨부]', '삽입]', '[기능명]', '[주요 코드 및 설명 작성]', '※ 추가 기능',
             '-- 서비스를 명확히', '-- 아래 사용 기술', '본인이 구현한 핵심 기능을', '그림으로 작성한다', '역할을 설명한다.']


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    sys.stderr.reconfigure(encoding='utf-8')
    with zipfile.ZipFile(TEMPLATE) as z:
        entries = {name: z.read(name) for name in z.namelist() if not name.endswith('/')}
    document = entries['word/document.xml'].decode('utf-8')
    body_start = document.index('<w:body>') + len('<w:body>')
    body_end = document.index('</w:body>')
    tpl = Template(document[body_start:body_end])
    media = Media()
    fill(tpl, media)
    document = document[:body_start] + tpl.build() + document[body_end:]

    rels = entries['word/_rels/document.xml.rels'].decode('utf-8')
    new_rels = ''.join(f'<Relationship Id="{rid}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/'
                       f'image" Target="{path[len("word/"):]}"/>' for path, _, rid in media.files)
    rels = rels.replace('</Relationships>', new_rels + '</Relationships>')
    types = entries['[Content_Types].xml'].decode('utf-8')
    if 'Extension="png"' not in types:
        types = types.replace('<Default ', '<Default Extension="png" ContentType="image/png"/><Default ', 1)
    styles = use_hangul_font(entries['word/styles.xml'].decode('utf-8'))

    # 검사: XML이 깨지지 않았는지, 양식의 안내 문구가 남지 않았는지
    for name, xml in (('document.xml', document), ('document.xml.rels', rels), ('[Content_Types].xml', types),
                      ('styles.xml', styles)):
        try:
            ET.fromstring(xml)
        except ET.ParseError as e:
            raise SystemExit(f'{name}의 XML이 깨짐: {e}')
    text = plain_text(document)
    left = [s for s in LEFTOVERS if s in text]
    if left:
        raise SystemExit(f'양식의 안내 문구가 남음: {left}')
    if LEAKED_KEY.search(text):
        raise SystemExit('보고서에 가리지 않은 인증키가 있음')

    entries['word/document.xml'] = document.encode('utf-8')
    entries['word/_rels/document.xml.rels'] = rels.encode('utf-8')
    entries['word/styles.xml'] = styles.encode('utf-8')
    entries['[Content_Types].xml'] = types.encode('utf-8')
    for path, data, _ in media.files:
        entries[path] = data

    OUT.parent.mkdir(exist_ok=True)
    try:
        with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as z:
            z.writestr('[Content_Types].xml', entries.pop('[Content_Types].xml'))
            for name, data in entries.items():
                z.writestr(name, data)
    except PermissionError:
        raise SystemExit(f'{OUT}에 쓸 수 없습니다. 한워드나 Word에서 열려 있으면 닫고 다시 실행하세요.')

    blanks = text.count('【직접 작성')
    print(f'만듦: {OUT.relative_to(ROOT)}')
    print(f'그림 {len(media.files)}개, 직접 작성할 칸 {blanks}개')
    if WIDE_BLOCKS:
        print(f'주의: 글자를 가장 작게 해도 줄이 넘치는 코드 블록 {len(WIDE_BLOCKS)}개 (너비 {WIDE_BLOCKS})')


if __name__ == '__main__':
    main()
