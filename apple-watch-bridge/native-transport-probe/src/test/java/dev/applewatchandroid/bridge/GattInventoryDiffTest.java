package dev.applewatchandroid.bridge;

import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class GattInventoryDiffTest {
    private static UUID id(int n) { return new UUID(0,n); }
    private static GattInventory sample(boolean reversed, int props) {
        GattInventory g = new GattInventory();
        if (reversed) g.service(id(2));
        g.service(id(1));
        g.characteristic(id(1),id(3),props);
        g.descriptor(id(4));
        if (!reversed) g.service(id(2));
        return g;
    }
    @Test public void orderDoesNotMatter() {
        assertEquals(GattInventoryDiff.Result.UNCHANGED,
                GattInventoryDiff.compare(sample(false,2),sample(true,2)));
    }
    @Test public void propertiesMatter() {
        assertEquals(GattInventoryDiff.Result.CHANGED,
                GattInventoryDiff.compare(sample(false,2),sample(false,8)));
    }
    @Test public void descriptorParentMatters() {
        GattInventory a = new GattInventory(), b = new GattInventory();
        a.service(id(1)); a.characteristic(id(1),id(2),2);
        a.descriptor(id(4)); a.characteristic(id(1),id(3),2);
        b.service(id(1)); b.characteristic(id(1),id(2),2);
        b.characteristic(id(1),id(3),2); b.descriptor(id(4));
        assertEquals(GattInventoryDiff.Result.CHANGED,GattInventoryDiff.compare(a,b));
    }
    @Test public void truncatedIsInconclusive() {
        GattInventory a = new GattInventory();
        for (int i=0;i<129;i++) a.service(id(i));
        assertEquals(GattInventoryDiff.Result.INCONCLUSIVE,GattInventoryDiff.compare(a,a));
    }
    @Test public void duplicateMultiplicityMatters() {
        GattInventory a = sample(false,2), b = sample(false,2);
        b.service(id(2));
        assertEquals(GattInventoryDiff.Result.CHANGED,GattInventoryDiff.compare(a,b));
    }
}
