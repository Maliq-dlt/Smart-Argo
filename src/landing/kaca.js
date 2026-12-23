// kaca pembesar di bingkai foto: n -1..1 di dalam bingkai, K 0..1. Tengah membesar, tepi memampat, jadi sambungan antarfoto melengkung
export const LENGKUNG = `vec2 lengkung(vec2 n,float K){ float r=dot(n,n)*.5; return n*vec2(1.-K*(.38-.74*r),1.-K*.38*(1.-r)); }`;
