package com.feple.feple_backend.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 관리자 화면의 조작 요소가 글자로 된 이름을 갖는지 검사한다. AI 브라우저와 화면 낭독기는 화면 배치가 아니라
 * 이 이름으로 입력칸과 버튼을 구분하므로, 이름이 없거나 줄마다 같으면 엉뚱한 항목을 조작할 수 있다.
 */
class AdminTemplateAccessibleNameTest {

    private static final Path ADMIN_DIR = Path.of("src/main/resources/templates/admin");
    private static final Set<String> CHECKED_DIRS = Set.of("festival", "artist");

    private static final Set<String> FORM_CONTROLS = Set.of("input", "select", "textarea");
    private static final List<String> NAME_ATTRIBUTES =
            List.of("aria-label", "th:aria-label", "aria-labelledby", "title");

    static Stream<Path> templates() throws IOException {
        try (Stream<Path> walk = Files.walk(ADMIN_DIR)) {
            return walk.filter(path -> path.toString().endsWith(".html"))
                    .filter(path -> CHECKED_DIRS.contains(ADMIN_DIR.relativize(path).getName(0).toString()))
                    .sorted()
                    .toList().stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("templates")
    void 입력칸은_이름을_갖는다(Path template) throws IOException {
        Document document = parse(template);

        assertThat(findAll(document, element -> isVisibleControl(element) && !hasName(element, document)))
                .as("label(for) 또는 aria-label이 없는 입력칸")
                .isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("templates")
    void 반복되는_줄의_버튼은_대상을_구분하는_이름을_갖는다(Path template) throws IOException {
        assertThat(findAll(parse(template), element -> isButton(element) && isInsideRepeatedRow(element)
                && !element.hasAttr("th:aria-label") && !element.hasAttr("th:text")))
                .as("th:aria-label에 대상 이름이 없는 반복 버튼")
                .isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("templates")
    void 팝업은_이름_있는_대화상자로_표시된다(Path template) throws IOException {
        assertThat(findAll(parse(template), element -> element.hasClass("modal-overlay")
                && !("dialog".equals(element.attr("role")) && element.hasAttr("aria-labelledby"))))
                .as("role=dialog 또는 aria-labelledby가 없는 팝업")
                .isEmpty();
    }

    private static Document parse(Path template) throws IOException {
        return Jsoup.parse(Files.readString(template));
    }

    private static List<String> findAll(Document document, Predicate<Element> condition) {
        return document.getAllElements().stream().filter(condition).map(Element::outerHtml).toList();
    }

    private static boolean isVisibleControl(Element element) {
        return FORM_CONTROLS.contains(element.tagName()) && !"hidden".equals(element.attr("type"));
    }

    private static boolean hasName(Element control, Document document) {
        return NAME_ATTRIBUTES.stream().anyMatch(control::hasAttr)
                || control.closest("label") != null
                || isLabelTarget(controlId(control), document);
    }

    /** id 속성이 없으면 th:field가 만들어 주는 id(= 필드 이름)를 쓴다. */
    private static String controlId(Element control) {
        return control.hasAttr("id") ? control.id() : control.attr("th:field").replaceAll("[*{}]", "");
    }

    private static boolean isLabelTarget(String id, Document document) {
        return !id.isEmpty()
                && document.getElementsByTag("label").stream().anyMatch(label -> id.equals(label.attr("for")));
    }

    private static boolean isButton(Element element) {
        return "button".equals(element.tagName()) || ("a".equals(element.tagName()) && element.hasClass("btn"));
    }

    private static boolean isInsideRepeatedRow(Element element) {
        return element.parents().stream().anyMatch(parent -> parent.hasAttr("th:each"));
    }
}
