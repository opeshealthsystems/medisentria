package com.opeshealth.medisentria.documents;

/** Malware scanning route. The only implementation here is a labelled TEST scanner; a real scanner must replace it before any real document is accepted. */
public interface DocumentScanner { boolean infected(byte[] content); }
