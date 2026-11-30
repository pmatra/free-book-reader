package com.localreader.offline;

import android.content.ContentResolver;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.text.Html;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

final class BookText {
    private static final int MAX_TEXT = 8_000_000;
    private static final int MAX_FILE = 80_000_000;

    static String read(ContentResolver resolver, Uri uri, String fileName, File cache)
            throws Exception {
        String name = fileName.toLowerCase(Locale.ROOT);
        String type = resolver.getType(uri);
        if (name.endsWith(".epub") || "application/epub+zip".equals(type)) {
            return withCopy(resolver, uri, cache, BookText::epub);
        }
        if (name.endsWith(".pdf") || "application/pdf".equals(type)) {
            if (Build.VERSION.SDK_INT < 35) {
                throw new IOException("PDF import requires Android 15. Try the EPUB edition.");
            }
            return withCopy(resolver, uri, cache, BookText::pdf);
        }
        if (name.endsWith(".txt") || "text/plain".equals(type)) {
            try (InputStream input = resolver.openInputStream(uri)) {
                return new String(readBytes(input), StandardCharsets.UTF_8);
            }
        }
        throw new IOException("Choose an EPUB, PDF, or TXT file.");
    }

    private interface Parser { String parse(File file) throws Exception; }

    private static String withCopy(ContentResolver resolver, Uri uri, File cache, Parser parser)
            throws Exception {
        File file = File.createTempFile("import-", ".book", cache);
        try {
            try (InputStream input = resolver.openInputStream(uri);
                 OutputStream output = new FileOutputStream(file)) {
                transfer(input, output, MAX_FILE);
            }
            return parser.parse(file);
        } finally {
            file.delete();
        }
    }

    private static byte[] readBytes(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        transfer(input, output, MAX_TEXT);
        return output.toByteArray();
    }

    private static void transfer(InputStream input, OutputStream output, int limit)
            throws IOException {
        if (input == null) throw new IOException("The file is unavailable.");
        byte[] buffer = new byte[8192];
        int total = 0;
        for (int length; (length = input.read(buffer)) != -1;) {
            total += length;
            if (total > limit) throw new IOException("This file is too large for the reader.");
            output.write(buffer, 0, length);
        }
    }

    private static String epub(File file) throws Exception {
        try (ZipFile zip = new ZipFile(file)) {
            Document container = xml(zip, "META-INF/container.xml");
            Element root = (Element) container.getElementsByTagNameNS("*", "rootfile").item(0);
            if (root == null) throw new IOException("The EPUB is missing its reading order.");
            String packagePath = root.getAttribute("full-path");
            Document book = xml(zip, packagePath);
            Map<String, String> chapters = new HashMap<>();
            NodeList items = book.getElementsByTagNameNS("*", "item");
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                chapters.put(item.getAttribute("id"), item.getAttribute("href"));
            }
            NodeList order = book.getElementsByTagNameNS("*", "itemref");
            StringBuilder text = new StringBuilder();
            java.net.URI base = new java.net.URI(null, null, "/" + packagePath, null);
            for (int i = 0; i < order.getLength(); i++) {
                Element item = (Element) order.item(i);
                if ("no".equals(item.getAttribute("linear"))) continue;
                String href = chapters.get(item.getAttribute("idref"));
                if (href == null || href.isEmpty()) continue;
                java.net.URI chapter = base.resolve(href.replace(" ", "%20"));
                if (chapter.isAbsolute() || chapter.getRawAuthority() != null) continue;
                String path = chapter.getPath();
                if (path == null || !path.startsWith("/")) continue;
                ZipEntry entry = zip.getEntry(path.substring(1));
                if (entry == null) throw new IOException("An EPUB chapter is missing.");
                String markup;
                try (InputStream input = zip.getInputStream(entry)) {
                    markup = new String(readBytes(input), StandardCharsets.UTF_8);
                }
                java.util.regex.Matcher body = java.util.regex.Pattern
                        .compile("(?is)<body\\b[^>]*>(.*?)</body\\s*>").matcher(markup);
                if (body.find()) markup = body.group(1);
                markup = markup.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>", "");
                append(text, Html.fromHtml(markup, Html.FROM_HTML_MODE_LEGACY).toString());
            }
            return text.toString();
        }
    }

    private static Document xml(ZipFile zip, String path) throws Exception {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null) throw new IOException("The EPUB structure is incomplete.");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try (InputStream stream = zip.getInputStream(entry)) {
            byte[] bytes = readBytes(stream);
            String source = new String(bytes, StandardCharsets.UTF_8);
            if (source.contains("<!DOCTYPE") || source.contains("<!ENTITY")
                    || source.indexOf(0) >= 0) {
                throw new IOException("This EPUB uses unsupported XML declarations.");
            }
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(source)));
        }
    }

    @android.annotation.TargetApi(35)
    private static String pdf(File file) throws IOException {
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(
                file, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer;
        try {
            renderer = new PdfRenderer(descriptor);
        } catch (IOException | RuntimeException error) {
            descriptor.close();
            throw error;
        }
        try (PdfRenderer document = renderer) {
            StringBuilder text = new StringBuilder();
            for (int index = 0; index < document.getPageCount(); index++) {
                try (PdfRenderer.Page page = document.openPage(index)) {
                    for (var content : page.getTextContents()) append(text, content.getText());
                }
            }
            return text.toString();
        }
    }

    private static void append(StringBuilder output, String text) throws IOException {
        if (output.length() + text.length() + 2 > MAX_TEXT) {
            throw new IOException("The extracted text is too large.");
        }
        output.append(text).append("\n\n");
    }
}
