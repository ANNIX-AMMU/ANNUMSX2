#!/usr/bin/env python3
"""Execute the production mask-emission method through a checked SSE emitter model.

The independent oracle implements the four VIF lane modes. The old address-base
mutation must fail, proving this test detects the upstream regression.
"""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'pcsx2/x86/Vif_UnpackSSE.cpp'

HARNESS = r'''
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <stdexcept>
using u32 = std::uint32_t;
using sptr = std::intptr_t;
using Vector = std::array<u32,4>;
alignas(16) u32 nVifMask[3][4][4]{};
struct xRegisterSSE { Vector* lanes; };
Vector temporary{};
xRegisterSSE xmm3{&temporary};
sptr rax{};
sptr dstIndirect{};
struct Memory { sptr address; };
struct Access { Memory operator[](sptr address) const { return {address}; } } ptr, ptr128;
void xLoadFarAddr(sptr& reg, const void* address) { reg = reinterpret_cast<sptr>(address); }
Vector maskAt(Memory memory) {
    const auto begin = reinterpret_cast<sptr>(nVifMask);
    if (memory.address < begin || memory.address + 16 > begin + static_cast<sptr>(sizeof(nVifMask)))
        throw std::runtime_error("mask load outside nVifMask table");
    Vector result; std::memcpy(result.data(), reinterpret_cast<void*>(memory.address), 16); return result;
}
void xMOVAPS(const xRegisterSSE& dest, Memory source) { std::memcpy(dest.lanes->data(), reinterpret_cast<void*>(source.address), 16); }
void xMOVAPS(Memory dest, const xRegisterSSE& source) { std::memcpy(reinterpret_cast<void*>(dest.address), source.lanes->data(), 16); }
void xPAND(const xRegisterSSE& dest, Memory source) { auto value=maskAt(source); for(int i=0;i<4;i++) (*dest.lanes)[i] &= value[i]; }
void xPOR(const xRegisterSSE& dest, Memory source) { auto value=maskAt(source); for(int i=0;i<4;i++) (*dest.lanes)[i] |= value[i]; }
void xPOR(const xRegisterSSE& dest, const xRegisterSSE& source) { for(int i=0;i<4;i++) (*dest.lanes)[i] |= (*source.lanes)[i]; }
struct VifUnpackSSE_Simple { int curCycle; void doMaskWrite(const xRegisterSSE&) const; };
PRODUCTION_METHOD
int main() {
    try {
        for(int cycle=0;cycle<7;cycle++) for(int pattern=0;pattern<256;pattern++) {
            Vector input{0x10203040,0x50607080,0x90a0b0c0,0xd0e0f001};
            Vector dest{0xfeed1234,0xabcd5678,0x87654321,0x12345678};
            Vector expected{};
            for(int c=0;c<4;c++) for(int lane=0;lane<4;lane++) {
                const int mode=(pattern>>(lane*2))&3;
                nVifMask[0][c][lane]=mode==0 ? 0xffffffffu : 0;
                nVifMask[1][c][lane]=mode==3 ? 0xffffffffu : 0;
                nVifMask[2][c][lane]=mode==1 ? 0x11110000u+lane : mode==2 ? 0x22220000u+c : 0;
            }
            for(int lane=0;lane<4;lane++) {
                switch((pattern>>(lane*2))&3) {
                    case 0: expected[lane]=input[lane]; break;
                    case 1: expected[lane]=0x11110000u+lane; break;
                    case 2: expected[lane]=0x22220000u+std::min(cycle,3); break;
                    case 3: expected[lane]=dest[lane]; break;
                }
            }
            dstIndirect=reinterpret_cast<sptr>(dest.data());
            VifUnpackSSE_Simple{cycle}.doMaskWrite(xRegisterSSE{&input});
            if(dest!=expected) throw std::runtime_error("VIF lane result differs from scalar oracle");
        }
        std::cout << "PASS 1792 VIF cycle/mask cases\n";
        return 0;
    } catch(const std::exception& e) { std::cerr << e.what() << '\n'; return 2; }
}
'''

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--compiler', default='g++')
    args = parser.parse_args()
    source = SOURCE.read_text()
    method = re.search(r'void VifUnpackSSE_Simple::doMaskWrite\(const xRegisterSSE& regX\) const\n\{.*?\n\}', source, re.S)
    if method is None:
        raise SystemExit('Production mask method not found')
    with tempfile.TemporaryDirectory() as directory:
        directory = Path(directory)
        def compile_and_run(text, name):
            cpp=directory/(name+'.cpp'); exe=directory/(name+'.exe')
            cpp.write_text(HARNESS.replace('PRODUCTION_METHOD', text))
            if Path(args.compiler).stem.lower() in ('clang-cl','cl'):
                command=[args.compiler,'/nologo','/std:c++17','/EHsc',str(cpp),'/Fe:'+str(exe),'/Fo:'+str(directory/(name+'.obj'))]
            else:
                command=[args.compiler,'-std=c++17','-O2',str(cpp),'-o',str(exe)]
            subprocess.run(command, check=True, cwd=directory)
            return subprocess.run([str(exe)], text=True, capture_output=True)
        result=compile_and_run(method.group(), 'fixed')
        if result.returncode:
            raise SystemExit(result.stderr)
        print(result.stdout.strip())
        old=method.group().replace('reinterpret_cast<sptr>(nVifMask);','reinterpret_cast<sptr>(nVifMask[2]);')
        if old == method.group():
            raise SystemExit('Could not create old-base regression mutation')
        mutant=compile_and_run(old, 'old_base')
        if mutant.returncode == 0:
            raise SystemExit('Regression test failed to detect old mask base')
        print('PASS old mask-base mutation is rejected')

if __name__ == '__main__':
    main()
