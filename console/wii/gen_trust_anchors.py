#!/usr/bin/env python3
"""
Converts console/hal/certs/roots.pem into BearSSL static br_x509_trust_anchor arrays
(console/wii/src/wii_trust_anchors.h) using pure Python stdlib (zero external deps).
"""
import base64
import pathlib
import re
import sys


def read_tlv(data, off):
    tag = data[off]
    off += 1
    length = data[off]
    off += 1
    if length & 0x80:
        n = length & 0x7F
        length = int.from_bytes(data[off:off + n], "big")
        off += n
    return tag, off, off + length


def parse_cert_spki(der):
    """Extract (subject_dn_der, key_type, key_fields) from an X.509 DER certificate."""
    tag, s, e = read_tlv(der, 0)
    assert tag == 0x30
    tag, ts, te = read_tlv(der, s)  # tbsCertificate
    assert tag == 0x30
    p = ts
    # Optional version [0]
    if der[p] == 0xA0:
        _, _, p = read_tlv(der, p)
    _, _, p = read_tlv(der, p)  # serialNumber
    _, _, p = read_tlv(der, p)  # signature
    _, _, p = read_tlv(der, p)  # issuer
    _, _, p = read_tlv(der, p)  # validity
    _, subj_s, subj_e = read_tlv(der, p)  # subject
    subj_der = der[p:subj_e]
    p = subj_e
    _, spki_s, spki_e = read_tlv(der, p)  # subjectPublicKeyInfo
    _, alg_s, alg_e = read_tlv(der, spki_s)  # algorithm
    _, oid_s, oid_e = read_tlv(der, alg_s)
    oid = der[oid_s:oid_e]
    # Check RSA vs EC OID
    RSA_OID = bytes([0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01])
    EC_OID = bytes([0x2A, 0x86, 0x48, 0xCE, 0x3D, 0x02, 0x01])
    _, bit_s, bit_e = read_tlv(der, alg_e)
    assert der[bit_s] == 0x00  # 0 unused bits
    pk_bytes = der[bit_s + 1:bit_e]

    if oid == RSA_OID:
        _, rs, _ = read_tlv(pk_bytes, 0)
        _, ns, ne = read_tlv(pk_bytes, rs)
        n = pk_bytes[ns:ne].lstrip(b"\x00")
        _, es, ee = read_tlv(pk_bytes, ne)
        exp = pk_bytes[es:ee].lstrip(b"\x00")
        return subj_der, "rsa", (n, exp)
    elif oid == EC_OID:
        # Parameter OID tells curve
        _, coid_s, coid_e = read_tlv(der, oid_e)
        coid = der[coid_s:coid_e]
        P256_OID = bytes([0x2A, 0x86, 0x48, 0xCE, 0x3D, 0x03, 0x01, 0x07])
        P384_OID = bytes([0x2B, 0x81, 0x04, 0x00, 0x22])
        if coid == P256_OID:
            curve = "BR_EC_secp256r1"
        elif coid == P384_OID:
            curve = "BR_EC_secp384r1"
        else:
            raise ValueError(f"Unsupported EC curve OID: {coid.hex()}")
        return subj_der, "ec", (curve, pk_bytes)
    else:
        raise ValueError(f"Unsupported key OID: {oid.hex()}")


def fmt_bytes(name, data):
    lines = [f"static const unsigned char {name}[] = {{"]
    for i in range(0, len(data), 16):
        chunk = ", ".join(f"0x{b:02X}" for b in data[i:i + 16])
        lines.append(f"    {chunk},")
    lines.append("};")
    return "\n".join(lines)


def main():
    root = pathlib.Path(__file__).resolve().parents[2]
    pem_path = root / "console" / "hal" / "certs" / "roots.pem"
    out_path = root / "console" / "wii" / "src" / "wii_trust_anchors.h"
    pem_text = pem_path.read_text(encoding="ascii")
    blocks = re.findall(r"-----BEGIN CERTIFICATE-----(.*?)-----END CERTIFICATE-----", pem_text, re.S)
    if not blocks:
        sys.exit("No PEM certificates found in " + str(pem_path))

    parts = [
        "/* Auto-generated from console/hal/certs/roots.pem by console/wii/gen_trust_anchors.py */",
        "#pragma once",
        '#include "bearssl.h"',
        "",
    ]
    tas = []
    for idx, b64 in enumerate(blocks):
        der = base64.b64decode("".join(b64.split()))
        subj, kind, fields = parse_cert_spki(der)
        parts.append(fmt_bytes(f"WII_TA{idx}_DN", subj))
        if kind == "rsa":
            n, e = fields
            parts.append(fmt_bytes(f"WII_TA{idx}_RSA_N", n))
            parts.append(fmt_bytes(f"WII_TA{idx}_RSA_E", e))
            tas.append(
                f"    {{ {{ (unsigned char*)WII_TA{idx}_DN, sizeof(WII_TA{idx}_DN) }}, BR_X509_TA_CA, "
                f"{{ BR_KEYTYPE_RSA, {{ .rsa = {{ (unsigned char*)WII_TA{idx}_RSA_N, sizeof(WII_TA{idx}_RSA_N), "
                f"(unsigned char*)WII_TA{idx}_RSA_E, sizeof(WII_TA{idx}_RSA_E) }} }} }} }},"
            )
        else:
            curve, q = fields
            parts.append(fmt_bytes(f"WII_TA{idx}_EC_Q", q))
            tas.append(
                f"    {{ {{ (unsigned char*)WII_TA{idx}_DN, sizeof(WII_TA{idx}_DN) }}, BR_X509_TA_CA, "
                f"{{ BR_KEYTYPE_EC, {{ .ec = {{ {curve}, (unsigned char*)WII_TA{idx}_EC_Q, sizeof(WII_TA{idx}_EC_Q) }} }} }} }},"
            )
        parts.append("")

    parts.append("static const br_x509_trust_anchor WII_TRUST_ANCHORS[] = {")
    parts.extend(tas)
    parts.append("};")
    parts.append(f"#define WII_TRUST_ANCHOR_COUNT {len(tas)}")
    parts.append("")
    out_path.write_text("\n".join(parts), encoding="ascii")
    print(f"Generated {out_path} with {len(tas)} trust anchors")


if __name__ == "__main__":
    main()
