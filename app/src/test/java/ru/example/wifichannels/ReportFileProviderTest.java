package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RunWith(RobolectricTestRunner.class)
public class ReportFileProviderTest {

    private static final String AUTHORITY = "ru.example.wifichannels.reports";

    private ReportFileProvider provider;
    private File sharedDirectory;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTHORITY;
        provider = Robolectric.buildContentProvider(ReportFileProvider.class)
                .create(info)
                .get();
        sharedDirectory = new File(context.getCacheDir(), "shared");
        sharedDirectory.mkdirs();
    }

    @Test
    public void getType_isAlwaysCsv() {
        assertEquals("text/csv", provider.getType(uriFor("anything.csv")));
    }

    @Test
    public void query_existingFile_returnsNameAndSize() throws IOException {
        writeFile("report.csv", "a;b;c\n1;2;3\n");

        Cursor cursor = provider.query(uriFor("report.csv"), null, null, null, null);

        assertTrue(cursor.moveToFirst());
        int nameIndex = cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME);
        int sizeIndex = cursor.getColumnIndexOrThrow(OpenableColumns.SIZE);
        assertEquals("report.csv", cursor.getString(nameIndex));
        assertEquals(new File(sharedDirectory, "report.csv").length(), cursor.getLong(sizeIndex));
    }

    @Test
    public void query_missingFile_returnsNull() {
        assertNull(provider.query(uriFor("missing.csv"), null, null, null, null));
    }

    @Test
    public void query_pathTraversalSegment_returnsNull() throws IOException {
        Context context = RuntimeEnvironment.getApplication();
        File outside = new File(context.getCacheDir(), "outside.txt");
        writeFile(outside, "secret");

        Uri traversalUri = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("../outside.txt")
                .build();

        assertNull(provider.query(traversalUri, null, null, null, null));
    }

    @Test
    public void openFile_existingFile_returnsReadableContent() throws IOException {
        writeFile("report.csv", "hello");

        ParcelFileDescriptor descriptor = provider.openFile(uriFor("report.csv"), "r");
        try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            byte[] bytes = stream.readAllBytes();
            assertEquals("hello", new String(bytes, StandardCharsets.UTF_8));
        }
    }

    @Test
    public void openFile_writeMode_throws() throws IOException {
        writeFile("report.csv", "hello");

        assertThrows(FileNotFoundException.class,
                () -> provider.openFile(uriFor("report.csv"), "w"));
    }

    @Test
    public void openFile_pathTraversalSegment_throws() throws IOException {
        Context context = RuntimeEnvironment.getApplication();
        writeFile(new File(context.getCacheDir(), "outside.txt"), "secret");

        Uri traversalUri = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("../outside.txt")
                .build();

        assertThrows(FileNotFoundException.class, () -> provider.openFile(traversalUri, "r"));
    }

    @Test
    public void insert_isUnsupported() {
        assertThrows(UnsupportedOperationException.class,
                () -> provider.insert(uriFor("report.csv"), null));
    }

    @Test
    public void deleteAndUpdate_areNoOps() {
        assertEquals(0, provider.delete(uriFor("report.csv"), null, null));
        assertEquals(0, provider.update(uriFor("report.csv"), null, null, null));
    }

    private static Uri uriFor(String fileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(fileName)
                .build();
    }

    private void writeFile(String name, String content) throws IOException {
        writeFile(new File(sharedDirectory, name), content);
    }

    private static void writeFile(File file, String content) throws IOException {
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}
