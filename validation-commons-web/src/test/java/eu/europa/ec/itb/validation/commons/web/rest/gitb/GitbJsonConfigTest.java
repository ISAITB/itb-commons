package eu.europa.ec.itb.validation.commons.web.rest.gitb;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.ZonedDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GitbJsonConfigTest {

    private JsonMapper mapper() {
        var builder = JsonMapper.builder();
        new GitbJsonConfig().gitbModelJsonMapperCustomizer().customize(builder);
        return builder.build();
    }

    @Test
    void testNullAndEmptyPropertiesOmitted() {
        var report = new com.gitb.model.tr.TAR();
        report.setResult(com.gitb.model.tr.TestResultType.SUCCESS);
        report.setDate(ZonedDateTime.parse("2026-01-02T03:04:05+02:00"));
        report.setCounters(new com.gitb.model.tr.ValidationCounters());
        report.getCounters().setNrOfErrors(0);
        var item = new com.gitb.model.tr.ReportItem();
        item.setDescription("desc");
        item.setLevel(com.gitb.model.tr.SeverityLevel.ERROR);
        report.getItems().add(item);
        var content = new com.gitb.model.core.AnyContent();
        content.setName("input");
        report.setContext(content);
        var response = new com.gitb.model.vs.ValidationResponse();
        response.setReport(report);

        var tree = mapper().valueToTree(response);

        var reportNode = tree.get("report");
        assertEquals("SUCCESS", reportNode.get("result").asString());
        assertTrue(reportNode.get("date").asString().startsWith("2026-01-02T03:04:05"));
        assertFalse(reportNode.has("id"));
        assertFalse(reportNode.has("name"));
        assertFalse(reportNode.has("overview"));
        // Zero values are kept.
        assertEquals(0, reportNode.get("counters").get("nrOfErrors").asInt());
        assertFalse(reportNode.get("counters").has("nrOfWarnings"));
        var itemNode = reportNode.get("items").get(0);
        assertEquals("ERROR", itemNode.get("level").asString());
        assertEquals("desc", itemNode.get("description").asString());
        assertFalse(itemNode.has("location"));
        assertFalse(itemNode.has("assertionID"));
        var contextNode = reportNode.get("context");
        assertEquals("input", contextNode.get("name").asString());
        assertFalse(contextNode.has("item"));
        assertFalse(contextNode.has("value"));
    }

    @Test
    void testModuleDefinition() {
        var module = new com.gitb.model.vs.ValidationModule();
        module.setId("module");
        var param = new com.gitb.model.core.TypedParameter();
        param.setName("p");
        param.setUse(com.gitb.model.core.UsageEnumeration.R);
        module.getInputs().add(param);
        var response = new com.gitb.model.vs.GetModuleDefinitionResponse();
        response.setModule(module);

        var moduleNode = mapper().valueToTree(response).get("module");

        assertEquals("module", moduleNode.get("id").asString());
        assertFalse(moduleNode.has("configs"));
        assertFalse(moduleNode.has("outputs"));
        assertFalse(moduleNode.has("metadata"));
        var paramNode = moduleNode.get("inputs").get(0);
        assertEquals("R", paramNode.get("use").asString());
        assertFalse(paramNode.has("encoding"));
        assertFalse(paramNode.has("label"));
    }

    @Test
    void testOtherTypesUnaffected() {
        var node = mapper().valueToTree(new java.util.HashMap<String, Object>(Map.of("a", "b")));
        assertEquals("b", node.get("a").asString());
        var withNull = new java.util.HashMap<String, Object>();
        withNull.put("a", null);
        assertTrue(mapper().valueToTree(withNull).has("a"));
    }

}
