package com.example.messenger.common;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class Protocol {
    public static final String DELIMITER = "\t";

    private Protocol() {
    }

    public static String command(String name, String... parts) {
        StringBuilder builder = new StringBuilder();
        builder.append("<command name=\"").append(escapeXml(name)).append("\">");
        for (String part : parts) {
            builder.append("<part>")
                    .append(Base64.getEncoder().encodeToString((part == null ? "" : part).getBytes(StandardCharsets.UTF_8)))
                    .append("</part>");
        }
        builder.append("</command>");
        return builder.toString();
    }

    public static String[] split(String line) {
        if (line != null && line.trim().startsWith("<command")) {
            return splitXml(line);
        }
        return splitLegacy(line);
    }

    private static String[] splitXml(String line) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);

            Document document = factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)));
            Element command = document.getDocumentElement();
            NodeList partNodes = command.getElementsByTagName("part");
            String[] parts = new String[partNodes.getLength() + 1];
            parts[0] = command.getAttribute("name");
            for (int i = 0; i < partNodes.getLength(); i++) {
                String encoded = partNodes.item(i).getTextContent();
                parts[i + 1] = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            }
            return parts;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid XML protocol command", ex);
        }
    }

    private static String[] splitLegacy(String line) {
        String[] rawParts = line.split(DELIMITER, -1);
        String[] parts = new String[rawParts.length];
        parts[0] = rawParts[0];
        for (int i = 1; i < rawParts.length; i++) {
            parts[i] = decode(rawParts[i]);
        }
        return parts;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String escapeXml(String value) {
        return (value == null ? "" : value)
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
