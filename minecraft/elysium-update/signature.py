"""Checks a signature that sign.py made against the public keys in the mod. For release.py and publish.py."""
import base64, hashlib, pathlib, struct

KEYS = pathlib.Path(__file__).resolve().parent / "src/main/resources/elysium_update.pub"


def message(body):
    """What ssh-keygen -Y sign -n elysium-update puts its signature on."""
    text = lambda b: struct.pack(">I", len(b)) + b
    return b"SSHSIG" + text(b"elysium-update") + text(b"") + text(b"sha512") + text(hashlib.sha512(body).digest())


def fits(body, signature, keys=None):
    """The name of the key that signed it, or None."""
    from cryptography.exceptions import InvalidSignature
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
    for line in (KEYS.read_text() if keys is None else keys).splitlines():
        if line.strip():
            try:
                Ed25519PublicKey.from_public_bytes(base64.b64decode(line.split()[1])[-32:]).verify(base64.b64decode(signature), message(body))
                return line.split()[2]
            except (InvalidSignature, ValueError):
                pass
    return None
