.PHONY: all OneHotEncoder PriorityBinEncoder TreePriorityEncoder AXI4ArbiterBridge RV32IDecoder ParallelAddTree ParallelMaxTree SklanskyAdder PrefixCompactor AXI4ARQueue BitFindOneDemo clean

all: OneHotEncoder PriorityBinEncoder TreePriorityEncoder AXI4ArbiterBridge RV32IDecoder ParallelAddTree ParallelMaxTree SklanskyAdder PrefixCompactor AXI4ARQueue BitFindOneDemo

OneHotEncoder:
	mill Demo.runMain encoder.OneHotEncoder

PriorityBinEncoder:
	mill Demo.runMain encoder.PriorityBinEncoder

TreePriorityEncoder:
	mill Demo.runMain encoder.TreePriorityEncoder

AXI4ArbiterBridge:
	mill Demo.runMain arbiter.AXI4ArbiterBridge

RV32IDecoder:
	mill Demo.runMain insDecode.RV32IDecoder

ParallelAddTree:
	mill Demo.runMain parallelOp.ParallelAddTree

ParallelMaxTree:
	mill Demo.runMain parallelOp.ParallelMaxTree

SklanskyAdder:
	mill Demo.runMain parallelOp.SklanskyAdder

PrefixCompactor:
	mill Demo.runMain parallelOp.PrefixCompactor

AXI4ARQueue:
	mill Demo.runMain queue.AXI4ARQueue

BitFindOneDemo:
	mill Demo.runMain bitSeqOp.BitFindOneDemo

clean:
	rm -rf out gen *.sv *.f
