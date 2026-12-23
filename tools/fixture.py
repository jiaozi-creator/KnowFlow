"""Deterministic OpenAI-compatible test double for CI. NO network calls to model providers."""
import json
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer

def respond(path,data):
    if path.endswith('/embeddings'):
        return {"data":[{"index":i,"embedding":[1.0]+[0.0]*1023} for i,_ in enumerate(data['input'])]}
    payload=json.loads(data['messages'][-1]['content'])
    state=payload['observation']
    if 'sources' in state:
        name,args='confirm_sources',{'value':'原文的起算点不同，需要人工确认'}
    elif not state['events']:
        name,args='hybrid_search',{'value':'交付'}
    else:
        sources={r['document']:r for r in state['evidence']}
        if len(sources)<2:
            name,args='abstain',{'value':'需要两份文档'}
        else:
            name,args='propose_review',{'value':'两份文档对交付时间的表述不同，请确认起算点。','quotes':[
                {'id':r['id'],'text':r['text'][:150]} for r in list(sources.values())[:2]]}
    assert name in [x['function']['name'] for x in data['tools']]
    call={'type':'function','id':'call_1','function':{'name':name,'arguments':json.dumps(args,ensure_ascii=False)}}
    return {'choices':[{'message':{'role':'assistant','tool_calls':[call]}}],'usage':{'total_tokens':42}}

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        data=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        body=json.dumps(respond(self.path,data)).encode()
        self.send_response(200)
        self.send_header('Content-Type','application/json')
        self.send_header('Content-Length',str(len(body)))
        self.end_headers()
        self.wfile.write(body)
if __name__=='__main__':
    ThreadingHTTPServer(('0.0.0.0',8181),Handler).serve_forever()

