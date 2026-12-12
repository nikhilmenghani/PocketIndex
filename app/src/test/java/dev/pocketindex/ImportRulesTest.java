package dev.pocketindex;
import org.junit.Test;
import static org.junit.Assert.*;

public class ImportRulesTest {
    @Test public void skipBooksAndKeepUnrelatedDocuments(){
        ImportRules r=new ImportRules(true,"","");
        assertFalse(r.allows("PersonalBackup/Books/Finance/manual.PDF"));
        assertFalse(r.allows("EBOOKS/book.txt"));
        assertFalse(r.allows("novel.EPUB"));
        assertTrue(r.allows("Work/Bookstore/paystub.pdf"));
        assertTrue(r.allows("Identity/Passport.pdf"));
        assertTrue(new ImportRules(false,"","").allows("Books/manual.pdf"));
    }
    @Test public void explicitFoldersAndExtensions(){
        ImportRules r=new ImportRules(false,"Archive; PersonalBackup\\Documents\\Old\nDownloads", ".PDF, jpg;*.docx\nzip");
        assertFalse(r.allows("ARCHIVE/notes.txt"));
        assertFalse(r.allows("PersonalBackup/Documents/Old/report.csv"));
        assertFalse(r.allows("images/photo.JPG"));
        assertFalse(r.allows("plain.pdf"));
        assertFalse(r.allows("Downloads/plain.txt"));
        assertTrue(r.allows("Archives/report.csv"));
        assertTrue(r.allows("Other/Old/report.csv"));
        assertTrue(r.allows("Archive.txt"));
        assertTrue(r.allows("Identity/report.csv"));
    }
    @Test public void roundtripAndBundlePath()throws Exception{
        ImportRules r=ImportRules.from(new ImportRules(true,"Tax/Old","png").json());
        assertTrue(r.skipBooks);
        assertFalse(r.allows("CorporateBackup/Tax/Old/report.pdf"));
        assertFalse(r.allows("PersonalBackup\\Books\\item.pdf"));
        assertTrue(r.allows("CorporateBackup/Tax/T4.pdf"));
        assertThrows(IllegalArgumentException.class,()->new ImportRules(false,"","pdf/zip"));
        assertThrows(IllegalArgumentException.class,()->new ImportRules(false,"../secret",""));
    }
}
