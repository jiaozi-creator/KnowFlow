"""Run only on the throwaway local fixture stack. Creates a test user and persists test data."""
import concurrent.futures as cf
import json,secrets,time,uuid
from pathlib import Path
from urllib import request,error
base='http://127.0.0.1:3000'
root=Path(__file__).resolve().parents[1]
token=''
def api(path,body=None,filename=None,expect=(200,)):
    headers={'Authorization':'Bearer '+token} if token else {}
    headers['Origin']=base
    payload=None
    if filename:
        b=uuid.uuid4().hex
        headers['Content-Type']='multipart/form-data; boundary='+b
        payload=(f'--{b}\r\nContent-Disposition: form-data; name="file"; filename="{filename}"\r\n'
            'Content-Type: text/markdown\r\n\r\n').encode()+(root/'demo'/filename).read_bytes()+f'\r\n--{b}--\r\n'.encode()
    elif body is not None:
        headers['Content-Type']='application/json'
        payload=json.dumps(body).encode()
    req=request.Request(base+'/api'+path,payload,headers)
    try:
        with request.build_opener(request.ProxyHandler({})).open(req,timeout=20) as r:
            assert r.status in expect
            return json.load(r)['data']
    except error.HTTPError as e:
        if e.code in expect:return e.code
        raise

def wait_for(fn,seconds=150):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        if result:=fn():return result
        time.sleep(1)
    raise TimeoutError('Condition not reached')
def healthy():
    try:
        with request.build_opener(request.ProxyHandler({})).open(base+'/actuator/health',timeout=3) as r:
            return json.load(r)['status']=='UP'
    except Exception:return False

def main():
    global token
    wait_for(healthy,240)
    user=api('/auth/register',dict(email=uuid.uuid4().hex+'@example.org',password=secrets.token_hex(12),
        displayName='CI',organizationName='Review CI'))
    token=user['accessToken']
    kb=api('/knowledge-bases',dict(name='CI scope',visibility='PRIVATE',departmentIds=[],memberIds=[]))['id']
    docs=f'/knowledge-bases/{kb}/documents'
    for filename in ['sales.md','contract.md']:api(docs,filename=filename)
    wait_for(lambda:sum(x['status']=='READY' for x in api(docs))==2)
    print('PASS two indexed documents')
    data=dict(kb=kb,goal='比较交付时限',mode='model',requestId=str(uuid.uuid4()))
    run=api('/reviews',data)
    assert api('/reviews',data)['id']==run['id']
    path='/reviews/'+run['id']
    def finished():
        r=api(path)
        return r if r['state']['phase'] not in ('ACTIVE','VERIFYING') else None
    done=wait_for(finished)
    assert done['state']['phase']=='REVIEW',done['state']['phase']
    trace=api(path+'/trace')
    assert [s['tool'] for s in trace if s['outcome']=='SUCCESS']==['hybrid_search','propose_review','confirm_sources']
    usage=api('/reviews/usage?kb='+str(kb))
    assert usage['reportedTokens']==126 and usage['tenantCalls']==3
    print('PASS client-independent retrieval, proposal and evidence verification')
    def approve(_):return api(path+'/decision',dict(decision='approve',rev=done['rev']),expect=(200,409))
    with cf.ThreadPoolExecutor(max_workers=8) as pool: results=list(pool.map(approve,range(16)))
    assert results.count(409)==15 and api(path)['ticket']
    assert api(path+'/resolve',{'text':'以签署合同为准'})['resolution']=='以签署合同为准'
    print('PASS one winner in 16 approvals, ticket resolved')
if __name__=='__main__':main()

