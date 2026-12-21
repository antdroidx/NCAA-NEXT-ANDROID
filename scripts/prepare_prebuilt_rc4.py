"""Reject the retired RC4 core so new wrappers cannot silently lose engine fixes."""

def prepare(apk, source):
    raise RuntimeError("RC4 native reuse is retired: the wrapper requires Extended 0.2.7. Use a full native build.")


if __name__ == "__main__":
    prepare(None, None)
