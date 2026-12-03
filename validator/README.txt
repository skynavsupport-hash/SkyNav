vali-xsn 1.0 – validation program for SkyNav IGC files (manufacturer code XSN)
===============================================================================

SkyNav (Android paragliding flight computer, https://skynav-live.skynav4all.workers.dev)
writes a G (security) record at the end of every IGC file. This program checks it.

Usage
  vali-xsn <file.igc>            (Windows: vali-xsn.exe <file.igc>)

Result
  exit code 0, prints "PASSED: valid SkyNav IGC file"
  exit code 1, prints "FAILED: …"   (no SkyNav G record, or the file was changed)
  exit code 2                       usage / file read error

Binaries (static, no installation or libraries needed)
  vali-xsn.exe          Windows, 32-bit (runs on 64-bit Windows too)
  vali-xsn-win64.exe    Windows, 64-bit
  vali-xsn-linux-x64    Linux x86-64
  vali-xsn-linux-x86    Linux 32-bit

Test files
  sample-signed.igc     → PASSED
  sample-edited.igc     → FAILED (one B record changed)

How the record works
  ECDSA P-256 with SHA-256, signed on the phone when the flight is saved. Signed content: every
  line of the file except G lines and empty lines, each without its line ending and followed by
  "\n" (so CRLF/LF conversions don't matter). Written as two lines at the end of the file:
    G01<r, 64 hex digits>
    G02<s, 64 hex digits>
  The digit after "G0" is the key version (1 for now). The program holds only public keys.

Source: vali-xsn.go (Go standard library only). Build: GOOS=windows GOARCH=386 go build -o vali-xsn.exe .
Contact: skynav.support@gmail.com
