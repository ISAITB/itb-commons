package eu.europa.ec.itb.validation.commons.gitb;

import com.gitb.core.ConfigurationType;
import com.gitb.core.TypedParameter;
import com.gitb.core.UsageEnumeration;
import com.gitb.core.ValidationModule;
import com.gitb.core.ValueEmbeddingEnumeration;
import com.gitb.tr.BAR;
import com.gitb.tr.ObjectFactory;
import com.gitb.tr.TAR;
import com.gitb.tr.TestAssertionGroupReportsType;
import com.gitb.tr.TestResultType;
import org.junit.jupiter.api.Test;

import javax.xml.datatype.DatatypeFactory;
import java.math.BigInteger;
import java.time.ZonedDateTime;
import java.util.GregorianCalendar;

import static org.junit.jupiter.api.Assertions.*;

class GitbModelConverterTest {

    @Test
    void testRequestToJaxb() {
        var request = new com.gitb.model.vs.ValidateRequest();
        request.setSessionId("session1");
        var config = new com.gitb.model.core.Configuration();
        config.setName("c1");
        config.setValue("v1");
        request.getConfig().add(config);
        var input = new com.gitb.model.core.AnyContent();
        input.setName("map");
        input.setType("map");
        var child = new com.gitb.model.core.AnyContent();
        child.setName("content");
        child.setValue("ABC");
        child.setType("string");
        child.setEmbeddingMethod(com.gitb.model.core.ValueEmbeddingEnumeration.BASE_64);
        child.setEncoding("UTF-8");
        child.setMimeType("text/plain");
        child.setForContext(true);
        child.setForDisplay(false);
        input.getItem().add(child);
        request.getInput().add(input);

        var result = GitbModelConverter.toJaxb(request);

        assertEquals("session1", result.getSessionId());
        assertEquals(1, result.getConfig().size());
        assertEquals("c1", result.getConfig().get(0).getName());
        assertEquals("v1", result.getConfig().get(0).getValue());
        assertEquals(1, result.getInput().size());
        var resultChild = result.getInput().get(0).getItem().get(0);
        assertEquals("content", resultChild.getName());
        assertEquals("ABC", resultChild.getValue());
        assertEquals(ValueEmbeddingEnumeration.BASE_64, resultChild.getEmbeddingMethod());
        assertEquals("UTF-8", resultChild.getEncoding());
        assertEquals("text/plain", resultChild.getMimeType());
        assertTrue(resultChild.isForContext());
        assertFalse(resultChild.isForDisplay());
    }

    @Test
    void testNullRequestToJaxb() {
        var result = GitbModelConverter.toJaxb((com.gitb.model.vs.ValidateRequest) null);
        assertNotNull(result);
        assertTrue(result.getInput().isEmpty());
    }

    @Test
    void testTarToModel() throws Exception {
        var factory = new ObjectFactory();
        var tar = new TAR();
        tar.setId("id1");
        tar.setName("name1");
        tar.setResult(TestResultType.FAILURE);
        tar.setDate(DatatypeFactory.newInstance().newXMLGregorianCalendar(GregorianCalendar.from(ZonedDateTime.parse("2026-01-02T03:04:05+02:00"))));
        tar.setOverview(new com.gitb.tr.ValidationOverview());
        tar.getOverview().setProfileID("profile");
        tar.getOverview().setNote("note");
        tar.setCounters(new com.gitb.tr.ValidationCounters());
        tar.getCounters().setNrOfAssertions(BigInteger.valueOf(3));
        tar.getCounters().setNrOfErrors(BigInteger.ONE);
        tar.getCounters().setNrOfWarnings(BigInteger.ONE);
        var context = new com.gitb.core.AnyContent();
        context.setName("ctx");
        var nested = new com.gitb.core.AnyContent();
        nested.setName("nested");
        nested.setValue("val");
        context.getItem().add(nested);
        tar.setContext(context);
        tar.setReports(new TestAssertionGroupReportsType());
        tar.getReports().getInfoOrWarningOrError().add(factory.createTestAssertionGroupReportsTypeInfo(bar("i1")));
        tar.getReports().getInfoOrWarningOrError().add(factory.createTestAssertionGroupReportsTypeWarning(bar("w1")));
        tar.getReports().getInfoOrWarningOrError().add(factory.createTestAssertionGroupReportsTypeError(bar("e1")));

        var result = GitbModelConverter.toModel(tar);

        assertEquals("id1", result.getId());
        assertEquals("name1", result.getName());
        assertEquals(com.gitb.model.tr.TestResultType.FAILURE, result.getResult());
        assertEquals(ZonedDateTime.parse("2026-01-02T03:04:05+02:00").toInstant(), result.getDate().toInstant());
        assertEquals("profile", result.getOverview().getProfileID());
        assertEquals("note", result.getOverview().getNote());
        assertEquals(3, result.getCounters().getNrOfAssertions());
        assertEquals(1, result.getCounters().getNrOfErrors());
        assertEquals(1, result.getCounters().getNrOfWarnings());
        assertEquals("nested", result.getContext().getItem().get(0).getName());
        assertEquals(3, result.getItems().size());
        assertEquals(com.gitb.model.tr.SeverityLevel.INFO, result.getItems().get(0).getLevel());
        assertEquals(com.gitb.model.tr.SeverityLevel.WARNING, result.getItems().get(1).getLevel());
        assertEquals(com.gitb.model.tr.SeverityLevel.ERROR, result.getItems().get(2).getLevel());
        assertEquals("e1", result.getItems().get(2).getDescription());
        assertEquals("loc-e1", result.getItems().get(2).getLocation());
        assertEquals("test-e1", result.getItems().get(2).getTest());
    }

    @Test
    void testNullTarToModel() {
        assertNull(GitbModelConverter.toModel((TAR) null));
        assertNull(GitbModelConverter.toModel(new com.gitb.vs.ValidationResponse()).getReport());
    }

    @Test
    void testModuleDefinitionToModel() {
        var response = new com.gitb.vs.GetModuleDefinitionResponse();
        var module = new ValidationModule();
        module.setId("module1");
        module.setOperation("V");
        module.setMetadata(new com.gitb.core.Metadata());
        module.getMetadata().setName("meta");
        module.getMetadata().setVersion("1.0");
        module.setInputs(new com.gitb.core.TypedParameters());
        var param = new TypedParameter();
        param.setName("p1");
        param.setType("string");
        param.setUse(UsageEnumeration.R);
        param.setKind(ConfigurationType.SIMPLE);
        param.setDesc("desc");
        module.getInputs().getParam().add(param);
        response.setModule(module);

        var result = GitbModelConverter.toModel(response);

        assertEquals("module1", result.getModule().getId());
        assertEquals("V", result.getModule().getOperation());
        assertEquals("meta", result.getModule().getMetadata().getName());
        assertEquals(1, result.getModule().getInputs().size());
        var resultParam = result.getModule().getInputs().get(0);
        assertEquals("p1", resultParam.getName());
        assertEquals("string", resultParam.getType());
        assertEquals(com.gitb.model.core.UsageEnumeration.R, resultParam.getUse());
        assertEquals(com.gitb.model.core.ConfigurationType.SIMPLE, resultParam.getKind());
        assertEquals("desc", resultParam.getDesc());
    }

    private BAR bar(String id) {
        var bar = new BAR();
        bar.setDescription(id);
        bar.setLocation("loc-" + id);
        bar.setTest("test-" + id);
        return bar;
    }

}
