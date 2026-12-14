#!/usr/bin/env python3
import json,sys
a=json.load(open(sys.argv[1],encoding='utf-8'))
b=json.load(open(sys.argv[2],encoding='utf-8'))
print('JVM',len(b['stars']),len(b['lanes']))
print('WEB',len(a['stars']),len(a['lanes']))
print('NAMES',[(i,x['name'],y['name']) for i,(x,y) in enumerate(zip(a['stars'],b['stars'])) if x['name']!=y['name']][:9])
for key in ['x','y','color','kind','special','planets','moons']:
  vals=[(i,x[key],y[key]) for i,(x,y) in enumerate(zip(a['stars'],b['stars'])) if x[key]!=y[key]]
  print(key,'diff count',len(vals),'first',vals[:3])
print('LANES_DIFF',[(i,x,y) for i,(x,y) in enumerate(zip(a['lanes'],b['lanes'])) if x!=y][:8])
print('SAME_STAR_ARRAY',a['stars']==b['stars'])
