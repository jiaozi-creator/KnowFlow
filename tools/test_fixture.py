from fixture import respond
import json

def call(state,names):
    payload={'messages':[{'content':json.dumps({'observation':state})}],
             'tools':[{'function':{'name':n}} for n in names]}
    f=respond('/chat/completions',payload)['choices'][0]['message']['tool_calls'][0]['function']
    return f['name'],json.loads(f['arguments'])

search=['hybrid_search','propose_review','abstain']
assert call({'events':[]},search)[0]=='hybrid_search'
assert call({'events':[1],'evidence':[]},search)[0]=='abstain'
rows=[{'id':i,'document':i,'text':str(i)*20} for i in range(2)]
name,value=call({'events':[1],'evidence':rows},search)
assert name=='propose_review' and len(value['quotes'])==2
assert call({'sources':rows},['confirm_sources'])[0]=='confirm_sources'
assert len(respond('/embeddings',{'input':['hello']})['data'][0]['embedding'])==1024
print('PASS fixture search, abstention, proposal, verifier, embedding shape')

