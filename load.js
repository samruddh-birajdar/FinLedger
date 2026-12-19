import http from 'k6/http';
import {check} from 'k6';
export const options={
    scenarios:{retries:{executor:'per-vu-iterations',vus:10,iterations:20,maxDuration:'2m'}},
    thresholds:{checks:['rate==1'],http_req_failed:['rate==0']},
    noCookiesReset:true
};
const url='http://127.0.0.1:8081/api';
export default function(){
    if(__ITER===0) http.get(url);
    const payment={id:'TEST-'+Math.floor(__ITER/2),action:'create',amount:25,title:'Synthetic payment'};
    const res=http.post(url,JSON.stringify(payment),{headers:{'Content-Type':'application/json'}});
    check(res,{'created once across retries':r=>r.status===200&&r.json().length===7+Math.floor(__ITER/2)});
    if(__ITER===19){
        const ledger=http.get(url+'/ledger');
        check(ledger,{'balanced statement':r=>r.json('operating')===9999750&&r.json('settlement')===250&&r.json('postings').length===20});
    }
}
