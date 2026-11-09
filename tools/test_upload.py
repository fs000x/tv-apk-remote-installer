"""模拟手机浏览器的 multipart 上传测试（强制 UTF-8 文件名字节）。"""
import sys
import uuid
import urllib.request

URL = sys.argv[1]
APK = sys.argv[2]
NAME = sys.argv[3] if len(sys.argv) > 3 else "test.apk"

boundary = "----ZCode" + uuid.uuid4().hex
body = bytearray()
body += ("--%s\r\n" % boundary).encode()
body += ('Content-Disposition: form-data; name="apk"; filename="%s"\r\n' % NAME).encode("utf-8")
body += b"Content-Type: application/vnd.android.package-archive\r\n\r\n"
with open(APK, "rb") as f:
    body += f.read()
body += ("\r\n--%s--\r\n" % boundary).encode()

req = urllib.request.Request(
    URL.rstrip("/") + "/upload",
    data=bytes(body),
    headers={"Content-Type": "multipart/form-data; boundary=%s" % boundary},
)
resp = urllib.request.urlopen(req, timeout=120)
print("upload:", resp.read().decode("utf-8"))
resp2 = urllib.request.urlopen(URL.rstrip("/") + "/list", timeout=10)
print("list:", resp2.read().decode("utf-8"))
