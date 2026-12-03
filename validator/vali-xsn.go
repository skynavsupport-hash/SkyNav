// vali-xsn: validation program for IGC files written by SkyNav (manufacturer code XSN).
//
//   vali-xsn <file.igc>
//
// Exit code 0 and "PASSED" when the file carries a valid SkyNav G record and is unchanged;
// 1 and "FAILED" when the record is missing or doesn't match (file edited, or not from SkyNav);
// 2 for usage or read errors.
//
// The G record is an ECDSA P-256 / SHA-256 signature over every line except G lines and empty
// lines, each line without its line ending and followed by "\n" (CRLF/LF don't matter), written as
//   G01<r: 64 hex digits>
//   G02<s: 64 hex digits>
// The digit after G0 is the key version; only the public keys are in this program.
package main

import (
	"bufio"
	"crypto/ecdsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/hex"
	"fmt"
	"math/big"
	"os"
	"strings"
)

const version = "1.0"

// public keys by version (X.509 SubjectPublicKeyInfo, base64)
var keys = map[string]string{
	"1": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE4TZDiu3DoalxoTh7yF3zWJbIf7VoI/TyFutayA2LWT5JDKDVjwmdAaTyvz3gT4p8nXixb5czsASHmIBk37zI9w==",
}

func fail(msg string) {
	fmt.Println("FAILED: " + msg)
	os.Exit(1)
}

func main() {
	if len(os.Args) != 2 || os.Args[1] == "-h" || os.Args[1] == "--help" {
		fmt.Printf("vali-xsn %s – checks the G record of SkyNav IGC files\nusage: vali-xsn <file.igc>\n", version)
		os.Exit(2)
	}
	f, err := os.Open(os.Args[1])
	if err != nil {
		fmt.Println("ERROR: " + err.Error())
		os.Exit(2)
	}
	defer f.Close()

	h := sha256.New()
	var r, s, kv string
	sc := bufio.NewScanner(f)
	sc.Buffer(make([]byte, 1<<20), 1<<20)
	first := true
	for sc.Scan() {
		line := strings.TrimRight(sc.Text(), "\r")
		if first {
			line = strings.TrimPrefix(line, "\xef\xbb\xbf")
			first = false
		}
		if line == "" {
			continue
		}
		if line[0] == 'G' {
			if len(line) == 67 && line[1] == '0' {
				switch line[2] {
				case '1':
					r = line[3:]
				case '2':
					s = line[3:]
				}
				kv = "1"
			}
			continue
		}
		h.Write([]byte(line))
		h.Write([]byte{'\n'})
	}
	if err := sc.Err(); err != nil {
		fmt.Println("ERROR: " + err.Error())
		os.Exit(2)
	}
	if r == "" || s == "" {
		fail("no SkyNav G record in this file")
	}
	der, _ := base64.StdEncoding.DecodeString(keys[kv])
	pk, err := x509.ParsePKIXPublicKey(der)
	if err != nil {
		fmt.Println("ERROR: bad public key")
		os.Exit(2)
	}
	pub := pk.(*ecdsa.PublicKey)
	rb, e1 := hex.DecodeString(r)
	sb, e2 := hex.DecodeString(s)
	if e1 != nil || e2 != nil {
		fail("G record is damaged")
	}
	if !ecdsa.Verify(pub, h.Sum(nil), new(big.Int).SetBytes(rb), new(big.Int).SetBytes(sb)) {
		fail("the file was changed after it was recorded, or it isn't from SkyNav")
	}
	fmt.Println("PASSED: valid SkyNav IGC file")
	os.Exit(0)
}
