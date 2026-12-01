// 编译用存根
package com.oplus.melody.btsdk.api.data;

import android.os.Parcelable;

public class CurrentNoiseModeInfo implements Parcelable {
    public void setType(int type) { }
    public int getType() { return -1; }
    public void setCurrentNoiseReductionModeValue(int index, boolean open) { }
    public int getCurrentNoiseReductionModeIndex() { return -1; }
    public boolean isNoiseReductionModeOpened(int index) { return false; }

    public int describeContents() { return 0; }
    public void writeToParcel(android.os.Parcel dest, int flags) { }
}
