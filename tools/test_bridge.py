import json,os,subprocess,sys,threading,uuid
from http.server import BaseHTTPRequestHandler,HTTPServer
from pathlib import Path
key=str(uuid.uuid4())
seen=[]
class Host(BaseHTTPRequestHandler):
    def do_GET(self):
        assert self.headers.get("Authorization")=="Bearer fake-session"
        seen.append(self.path)
        self.send_response(200)
        self.end_headers()
        self.wfile.write(json.dumps({"code":0,"data":{"id":key,"ticket":False,"resolution":None,
            "state":{"phase":"REVIEW","finding":"check","evidence":["private-source"]}}}).encode())
    def log_message(self,*args):pass

with HTTPServer(("127.0.0.1",0),Host) as http:
    threading.Thread(target=http.serve_forever,daemon=True).start()
    def message(i,method,**p):
        return {"jsonrpc":"2.0","id":i,"method":method,"params":p}
    requests=[message(1,"initialize"),{"jsonrpc":"2.0","method":"notifications/initialized"},
        message(2,"tools/list"),message(3,"tools/call",name="review_summary",arguments={"id":key}),
        message(4,"tools/call",name="approve",arguments={"id":key}),
        message(5,"tools/call",name="review_trace",arguments={"id":"../admin"}),
        message(6,"tools/call",name="review_history",arguments={"kb":1,"tenant":2}),message(7,"ping")]
    out=subprocess.check_output([sys.executable,str(Path(__file__).with_name("mcp_server.py"))],
        env=dict(os.environ,KF_URL="http://127.0.0.1:"+str(http.server_port),KF_ACCESS_TOKEN="fake-session"),
        text=True,input="".join(json.dumps(q)+"\n" for q in requests),timeout=10)
    http.shutdown()
    data=[json.loads(x)["result"] for x in out.splitlines()]
    assert len(data)==7 and len(data[1]["tools"])==3
    assert "private-source" not in out and "fake-session" not in out and "check" in out
    assert all(x["isError"] for x in data[3:6]) and seen==["/api/reviews/"+key]
    print("PASS MCP stdio handshake, discovery, read, redaction, rejected write/path/tenant, ping")

