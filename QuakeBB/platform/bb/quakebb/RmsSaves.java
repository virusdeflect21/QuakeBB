// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;
import javax.microedition.rms.RecordStore;
import javax.microedition.rms.RecordStoreException;
import javax.microedition.rms.RecordStoreNotFoundException;

/** Private to this MIDlet suite. No write access to the game data directory. */
public final class RmsSaves extends SlotStore {
    private final String prefix;
    public RmsSaves(String name) { prefix=name; }

    protected Bank open(int slot, int side, boolean create) throws IOException {
        String name=prefix+slot+(side==0?"a":"b");
        try {
            return new RmsBank(RecordStore.openRecordStore(name,create));
        } catch (RecordStoreNotFoundException e) {
            if (create) throw new IOException(e.toString());
            return null;
        } catch (RecordStoreException e) { throw new IOException(e.toString()); }
    }

    private static final class RmsBank implements Bank {
        private final RecordStore rs;
        RmsBank(RecordStore r) { rs=r; }
        public int size(int r) throws IOException {
            try { return r>=rs.getNextRecordID() ? -1 : rs.getRecordSize(r); }
            catch (RecordStoreException e) { throw new IOException(e.toString()); }
        }
        public void get(int r, byte[] dst,int pos) throws IOException {
            try { rs.getRecord(r,dst,pos); }
            catch (RecordStoreException e) { throw new IOException(e.toString()); }
        }
        public void put(int r, byte[] src,int pos,int n) throws IOException {
            try {
                if (r<rs.getNextRecordID()) rs.setRecord(r,src,pos,n);
                else if (rs.addRecord(src,pos,n)!=r) throw new IOException("RMS record sequence");
            } catch (RecordStoreException e) { throw new IOException(e.toString()); }
        }
        public void close() throws IOException {
            try { rs.closeRecordStore(); }
            catch (RecordStoreException e) { throw new IOException(e.toString()); }
        }
    }
}
