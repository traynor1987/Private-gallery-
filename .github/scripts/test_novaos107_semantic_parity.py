"""Model-free negative controls for F03 parity diagnostic."""
import types
import unittest
import numpy as np
from novaos107_semantic_parity import check_graph_dependencies, evaluate_parity

def value(name):
    return types.SimpleNamespace(name=name)

def node(ins, outs):
    return types.SimpleNamespace(input=ins, output=outs, attribute=[])

def graph(cross=False):
    return types.SimpleNamespace(
        input=list(map(value, ("pixel_values","input_ids","attention_mask"))),
        initializer=[], sparse_initializer=[],
        node=[node(["pixel_values"],["image_embeds"]),
              node(["input_ids","attention_mask"]+(["pixel_values"] if cross else []),["text_embeds"])],
        output=list(map(value, ("image_embeds","text_embeds"))))

class Session:
    def __init__(self, cross=False, constant=False, wrong_fetch=False):
        self.cross,self.constant,self.wrong_fetch=cross,constant,wrong_fetch
    def run(self,names,feed):
        image=np.zeros((1,512),dtype=np.float32);image[:,0]=1
        text=np.zeros((2,512),dtype=np.float32);text[:,0]=1
        if not self.constant:
            image[:,1]=float(np.sum(feed["pixel_values"],dtype=np.float64)/1000000)
            text[:,1]=feed["input_ids"][:,1]/100
        if self.cross:
            text[:,2]=image[0,1]
        if self.wrong_fetch and len(names)==1:
            text[:,2]+=1
        values={"image_embeds":image,"text_embeds":text}
        return [values[n] for n in names]

class Controls(unittest.TestCase):
    def test_independent_graph(self):
        self.assertEqual(check_graph_dependencies(graph()),
            {"image_embeds":["pixel_values"],"text_embeds":["attention_mask","input_ids"]})
    def test_cross_graph_rejected(self):
        with self.assertRaises(ValueError):check_graph_dependencies(graph(True))
    def test_independent_numerical(self):
        self.assertEqual(evaluate_parity(Session())["distinct_feed_count"],9)
    def test_cross_stream_rejected(self):
        with self.assertRaises(ValueError):evaluate_parity(Session(cross=True))
    def test_constant_output_rejected(self):
        with self.assertRaises(ValueError):evaluate_parity(Session(constant=True))
    def test_wrong_fetch_rejected(self):
        with self.assertRaises(ValueError):evaluate_parity(Session(wrong_fetch=True))

if __name__=="__main__":unittest.main()
