package com.localreader.offline;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class BookPositionsTest {
    @Test public void reopeningBooksRestoresIndependentOffsets() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        BookPositions store = new BookPositions(app);
        String a = BookPositions.localKey("First book"), b = BookPositions.localKey("Second book");
        store.saveLocal(a, 5);
        store.saveLocal(b, 2);
        store.saveKindle("B012345678", new JSONObject().put("label", "Page 12").put("offset", 8));
        BookPositions reopened = new BookPositions(app);
        assertEquals(5, reopened.local(BookPositions.localKey("First book"), 10, 0));
        assertEquals(2, reopened.local(b, 11, 0));
        assertEquals(4, reopened.local(a, 4, 0));
        assertEquals("Page 12", reopened.kindle("B012345678").getString("label"));
        assertEquals(8, reopened.kindle("B012345678").getInt("offset"));
    }
}
