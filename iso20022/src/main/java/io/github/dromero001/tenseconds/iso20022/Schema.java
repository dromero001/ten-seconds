package io.github.dromero001.tenseconds.iso20022;

import java.io.StringReader;
import java.net.URL;
import java.util.Objects;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.validation.SchemaFactory;
import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/** The official schemas, as published on iso20022.org. What does not follow them is neither sent nor read. */
enum Schema {
    PACS_008("pacs.008.001.08"), PACS_002("pacs.002.001.10"), PACS_028("pacs.028.001.03");

    final String message;
    final String namespace;
    private final javax.xml.validation.Schema schema;
    /** A parser is not safe to share between threads, and costs to build: one per thread, reset before each document. */
    private final ThreadLocal<DocumentBuilder> builders = ThreadLocal.withInitial(this::newBuilder);

    Schema(String message) {
        this.message = message;
        this.namespace = "urn:iso:std:iso:20022:tech:xsd:" + message;
        this.schema = load(message);
    }

    private static javax.xml.validation.Schema load(String message) {
        URL file = Objects.requireNonNull(Schema.class.getResource("/iso20022/" + message + ".xsd"));
        try {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newSchema(file);
        } catch (SAXException e) {
            throw new IllegalStateException("the bundled schema " + message + " cannot be read", e);
        }
    }

    /** Reads a document that follows the schema. No DTD, so no external entities and no entity bombs. */
    Document parse(String xml) {
        DocumentBuilder builder = builders.get();
        builder.reset();
        builder.setErrorHandler(new Strict());
        try {
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (SAXException | java.io.IOException e) {
            throw new InvalidMessageException("not a valid " + message + ": " + e.getMessage(), e);
        }
    }

    private DocumentBuilder newBuilder() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setExpandEntityReferences(false);
            factory.setSchema(schema);
            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Strict implements ErrorHandler {
        @Override
        public void warning(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void error(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXException {
            throw e;
        }
    }
}
